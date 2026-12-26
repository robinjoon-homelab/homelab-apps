import { writtenAssetIds } from '../../domain/document/assetReferences';
import type { Block } from '../../domain/document/block';
import { blocksEqual, withoutHash } from '../../domain/document/block';
import type { AgentDocument, BlockChange, DocumentMeta, SaveConflict } from '../../domain/document/document';
import type { ConflictChoice } from '../../domain/document/merge';
import { conflictingBlocks, hasOrderConflict, mergeAfterConflict } from '../../domain/document/merge';
import type { Clock } from '../shared/ports/Clock';
import { isApiError, isNotVisible, PathTakenError } from '../shared/ports/errors';
import { StaleDocumentError } from './ports/DocumentGateway';
import type { CurrentDocument, DocumentGateway, MetaPatch, SaveWarning } from './ports/DocumentGateway';
import type { RevocationReason } from '../../domain/document/documentEvents';
import { canEdit, type Permission } from '../../domain/space/permission';

/**
 * 호출자가 먼저 읽어서 넘긴 문서다. 앞선 저장들 뒤에서 대기열을 기다리므로, 실제로 상태를 바꿀 차례가 됐을 때
 * 호출자가 더는 원하지 않으면(권한 철회, 새 요청 시작) 버린다. 그사이 이 탭이 같은 버전의 더 뒤 리비전을 확인했을
 * 때도 버린다.
 */
export type RemoteRead = { readonly document: AgentDocument; readonly current: () => boolean };

export type SaveStatus = 'saved' | 'pending' | 'saving' | 'conflict' | 'error';

/**
 * 대기열의 마지막 저장이 어떻게 끝났는지 알려 준다. 저장되지 않은 내용으로 다음 단계를 진행하면 안 되는 호출자가
 * 쓴다.
 */
export type SaveOutcome = 'saved' | 'conflict' | 'error';

export type EditorSessionState = {
  readonly version: number;
  readonly revision: number;
  readonly meta: DocumentMeta;
  readonly status: SaveStatus;
  readonly conflicts: readonly SaveConflict[];
  readonly orderConflict: readonly Block[] | null;
  readonly errorMessage: string | null;
  readonly saveWarnings: readonly SaveWarning[];
  readonly lastSavedAt: Date | null;
  readonly revisionNameSuggestion: number | null;
};

/** 서버가 알려 준 본문이다. `blockChanges`는 문서를 통째로 읽은 응답에만 있다. */
type SeenBody = {
  readonly version: number;
  readonly revision: number;
  readonly blocks: readonly Block[];
  readonly blockChanges?: readonly BlockChange[];
};

type WriteAccessChange = { revoked: RevocationReason } | { permission: Permission };

function metaOf(document: CurrentDocument): DocumentMeta {
  return {
    title: document.title,
    path: document.path,
    status: document.status,
    tags: document.tags,
    assignee: document.assignee,
  };
}

function sameBlock(a: Block | null | undefined, b: Block | null | undefined): boolean {
  return a && b ? blocksEqual(a, b) : a === b;
}

function sameOrder(before: readonly Block[] | null, after: readonly Block[]): boolean {
  return (
    before !== null &&
    before.length === after.length &&
    before.every((block, index) => block.id === after[index]?.id)
  );
}

function sameBlocks(a: readonly Block[], b: readonly Block[]): boolean {
  return a.length === b.length && a.every((block, index) => blocksEqual(block, b[index] as Block));
}

const WRITES_CLOSED = '편집 권한을 확인하는 동안에는 저장하지 않습니다.';

function errorText(error: unknown, fallback: string): string {
  // 다시 시도해도 풀리지 않는 겹침이고, 그 경로의 문서가 목록에 보이지 않을 수도 있어 경로를 알려 준다.
  if (error instanceof PathTakenError) return error.message;
  if (isApiError(error, 'conflict'))
    return '다른 변경과 겹쳐 저장하지 못했습니다. 새로고침 후 다시 시도하세요.';
  if (isApiError(error, 'network')) return '서버에 연결할 수 없습니다. 연결 상태를 확인하세요.';
  return error instanceof Error && error.message !== '' ? error.message : fallback;
}

/**
 * 열린 문서 하나의 자동 저장 세션이다. 모든 요청은 이 클라이언트가 마지막으로 본 버전을 함께 보내고, 요청은 한 번에
 * 하나씩 실행한다. 본문 저장은 합쳐서 최신 블록 목록만 보낸다. 버전이 뒤처진 쓰기는 재시도하기 전에 여기서 현재
 * 문서와 병합한다. 충돌이 나면 사용자 입력을 지키고, 사용자가 블록마다 어느 쪽을 쓸지 고를 때까지 저장을 멈춘다.
 */
export class DocumentEditorSession {
  private readonly gateway: DocumentGateway;
  private readonly clock: Clock;
  private readonly documentId: string;
  private lastInputAt: Date;
  private finalizableVersion: number | null = null;
  private pendingNameSuggestion: { version: number; revision: number } | null = null;
  /** 호출자가 쓸 수 없는 동안 닫혀 있다. 이때 로컬 입력은 계속 쌓이고 아무것도 보내지 않는다. */
  private writable = true;
  private readonly metaBases = new Map<keyof DocumentMeta, { value: unknown; version: number }>();
  private pendingMeta: MetaPatch = {};
  private contentBaseVersion: number;
  private state: EditorSessionState;
  private base: readonly Block[];
  private savedMeta: DocumentMeta;
  private readonly confirmedAssets = new Set<string>();
  private served: { base: readonly Block[]; confirmed: number; ids: ReadonlySet<string> } | null = null;
  private latest: readonly Block[] | null = null;
  private contentScheduled = false;
  /** 마지막 요청을 보낸 뒤 사용자가 입력했다는 뜻이다. 편집기의 자동 저장 지연이 아직 진행 중일 수 있다. */
  private editedSinceSend = false;
  private chain: Promise<void> = Promise.resolve();
  private readonly listeners = new Set<() => void>();
  private readonly accessListeners = new Set<(change: WriteAccessChange) => void>();

  constructor(gateway: DocumentGateway, clock: Clock, document: AgentDocument) {
    this.gateway = gateway;
    this.clock = clock;
    this.documentId = document.id;
    this.lastInputAt = clock.now();
    this.contentBaseVersion = document.version;
    this.base = document.blocks.map(withoutHash);
    this.savedMeta = metaOf(document);
    this.state = {
      version: document.version,
      revision: document.revision,
      meta: this.savedMeta,
      status: 'saved',
      conflicts: [],
      orderConflict: null,
      errorMessage: null,
      saveWarnings: [],
      lastSavedAt: null,
      revisionNameSuggestion: null,
    };
    this.keepConfirmedAssets(document);
  }

  readonly getState = (): EditorSessionState => this.state;

  readonly subscribe = (listener: () => void): (() => void) => {
    this.listeners.add(listener);
    return () => this.listeners.delete(listener);
  };

  readonly onWriteAccess = (listener: (change: WriteAccessChange) => void): (() => void) => {
    this.accessListeners.add(listener);
    return () => this.accessListeners.delete(listener);
  };

  private closeWrites(change: WriteAccessChange): void {
    this.setWritable(false);
    for (const listener of this.accessListeners) listener(change);
  }

  private async keepRejectedDraft(error: unknown): Promise<boolean> {
    if (isApiError(error, 'unauthenticated')) {
      this.closeWrites({ revoked: 'unauthenticated' });
      return true;
    }
    if (!this.isWritable()) return true;
    if (!isNotVisible(error)) return false;
    // 관련 리소스가 없어서 쓰기가 실패했어도 문서는 여전히 편집을 허용할 수 있다.
    try {
      const current = await this.gateway.get(this.documentId);
      if (current.permission !== undefined && !canEdit(current.permission)) {
        this.closeWrites({ permission: current.permission });
        return true;
      }
      return !this.isWritable();
    } catch (failure) {
      if (isApiError(failure, 'unauthenticated')) this.closeWrites({ revoked: 'unauthenticated' });
      else if (isNotVisible(failure)) this.closeWrites({ revoked: 'not_found' });
      // 권한을 확인할 수 없으면 복구나 재시도에 쓸 수 있게 입력을 남겨 둔다.
      return true;
    }
  }

  /**
   * 서버 쓰기를 열거나 닫는다. 예를 들어 편집 권한을 잃으면 닫는다. 닫아도 로컬 입력은 버리지 않는다. 다시 열어도 그
   * 자체로는 아무것도 보내지 않으므로, 호출자가 먼저 새로 읽은 뒤 다음 저장이 평소처럼 나간다.
   */
  setWritable(writable: boolean): void {
    const closing = this.writable && !writable;
    this.writable = writable;
    if (closing && this.metaBases.size > 0) this.update({ meta: { ...this.savedMeta, ...this.pendingMeta } });
  }

  isWritable(): boolean {
    return this.writable;
  }

  private hasUnsavedInput(): boolean {
    return (this.latest !== null && !sameBlocks(this.latest, this.base)) || this.metaBases.size > 0;
  }

  /** 헤더 입력의 디바운스나 포커스 해제보다 먼저 필드의 원래 기준값을 잡아 둔다. */
  markMetaEdited(patch: MetaPatch): void {
    for (const key of Object.keys(patch) as (keyof DocumentMeta)[]) {
      if (!this.metaBases.has(key))
        this.metaBases.set(key, { value: this.savedMeta[key], version: this.state.version });
    }
    this.pendingMeta = { ...this.pendingMeta, ...patch };
    this.lastInputAt = this.clock.now();
    this.update({
      meta: { ...this.state.meta, ...patch },
      status: this.state.status === 'saved' ? 'pending' : this.state.status,
    });
  }

  private dropPendingMeta(key: keyof DocumentMeta): void {
    this.pendingMeta = Object.fromEntries(
      Object.entries(this.pendingMeta).filter(([field]) => field !== key),
    );
    this.metaBases.delete(key);
  }

  cancelMetaEdited(key: keyof DocumentMeta): void {
    this.dropPendingMeta(key);
    this.update({
      meta: { ...this.savedMeta, ...this.pendingMeta },
      status:
        this.metaBases.size === 0 && (this.latest === null || sameBlocks(this.latest, this.base))
          ? 'saved'
          : this.state.status,
    });
  }

  /** 서버가 마지막으로 확인한 블록이다. */
  baseBlocks(): readonly Block[] {
    return this.base;
  }

  /**
   * 서버가 지금 줄 수 있는 첨부의 ID다. 서버는 저장된 본문과 확정된 리비전이 참조하는 첨부만 준다. 확정되기 전에 덮인
   * 저장에만 있던 첨부는 주지 않으므로 한 번 저장했다고 계속 넣어 두지 않는다. 내용이 같으면 같은 집합을 돌려준다.
   */
  servedAssets(): ReadonlySet<string> {
    const last = this.served;
    if (last?.base === this.base && last.confirmed === this.confirmedAssets.size) return last.ids;
    const ids = new Set([...this.confirmedAssets, ...writtenAssetIds(this.base)]);
    const same = last?.ids.size === ids.size && [...ids].every((id) => last.ids.has(id));
    this.served = { base: this.base, confirmed: this.confirmedAssets.size, ids: same ? last.ids : ids };
    return this.served.ids;
  }

  /** 확정된 리비전에 들어간 것이 확실한 첨부만 기억한다. 새 본문과 버전을 반영하기 전에 부른다. */
  private keepConfirmedAssets(seen: SeenBody): void {
    const kept: Block[] = [];
    // 바로 다음 쓰기에서 리비전이 올랐다면 서버가 앞 본문을 확정한 것이다. 더 건너뛰었으면 그사이 덮였을 수 있다.
    if (
      this.contentBaseVersion === this.state.version &&
      seen.version <= this.state.version + 1 &&
      seen.revision > this.state.revision
    )
      kept.push(...this.base);
    if (seen.blockChanges !== undefined) {
      // 확정 전 변경이 남은 블록에는 아직 없는 다음 리비전 번호가 붙는다.
      const unconfirmed = new Set(
        seen.blockChanges.filter(({ revision }) => revision > seen.revision).map(({ blockId }) => blockId),
      );
      kept.push(...seen.blocks.filter(({ id }) => !unconfirmed.has(id)));
    }
    for (const id of writtenAssetIds(kept)) this.confirmedAssets.add(id);
  }

  /** 사용자가 지금 가진 블록이다. 저장하지 않은 편집도 포함한다. */
  currentBlocks(): readonly Block[] {
    return this.latest ?? this.base;
  }

  /** 대기열의 요청이 모두 끝날 때까지 기다린 뒤 본문이 어떻게 저장됐는지 알려 준다. */
  async idle(): Promise<SaveOutcome> {
    await this.chain;
    if (this.state.status === 'conflict') return 'conflict';
    if (this.state.status === 'error' || (!this.writable && this.hasUnsavedInput())) return 'error';
    return 'saved';
  }

  /** 자동 저장 지연이 끝나기 전이라도 사용자가 입력하는 즉시 문서를 저장 전 상태로 표시한다. */
  markEdited(blocks?: readonly Block[]): void {
    if (blocks !== undefined) this.latest = blocks;
    this.lastInputAt = this.clock.now();
    this.editedSinceSend = true;
    if (this.state.status === 'saved') this.update({ status: 'pending' });
    // 충돌 화면도 저장 지연을 기다리지 않고 사용자가 지금 고를 내용을 보여 준다.
    else if (this.state.status === 'conflict' && blocks !== undefined) this.update({});
  }

  saveContent(blocks: readonly Block[]): Promise<SaveOutcome> {
    this.latest = blocks;
    if (!this.writable) {
      if (this.state.status === 'saved') this.update({ status: 'pending' });
      return Promise.resolve('error');
    }
    if (this.state.status === 'conflict') return this.idle();
    if (this.state.status !== 'saving') this.update({ status: 'pending' });
    if (!this.contentScheduled) {
      this.contentScheduled = true;
      void this.enqueue(() => this.flushContent());
    }
    return this.idle();
  }

  async flushMeta(): Promise<boolean> {
    if (Object.keys(this.pendingMeta).length === 0) return true;
    return this.patchMeta(this.pendingMeta);
  }

  /** 메타데이터를 낙관적으로 바꾼다. 서버가 거부하면 마지막으로 저장된 값으로 되돌린다. */
  patchMeta(patch: MetaPatch): Promise<boolean> {
    if (!Object.keys(patch).every((key) => this.metaBases.has(key as keyof DocumentMeta)))
      this.markMetaEdited(patch);
    if (!this.writable) {
      this.update({ meta: { ...this.state.meta, ...patch } });
      return Promise.resolve(false);
    }
    // 기준값 객체는 복사하지 않고 공유한다. 앞서 보낸 자기 쓰기가 성공하면 이미 대기열에 있는 쓰기의 기준도 함께
    // 갱신해야 하기 때문이다.
    const baselines = new Map(this.metaBases);
    const input = { ...this.pendingMeta };
    this.update({ meta: { ...this.state.meta, ...patch } });
    let saved = false;
    return this.enqueue(async () => {
      if (!this.writable) return;
      try {
        const document = await this.saveMeta(patch, baselines);
        for (const key of Object.keys(patch) as (keyof DocumentMeta)[]) {
          if (JSON.stringify(this.pendingMeta[key]) === JSON.stringify(input[key])) {
            this.dropPendingMeta(key);
          } else {
            const baseline = this.metaBases.get(key);
            if (baseline !== undefined) {
              baseline.value = document[key];
              baseline.version = document.version;
            }
          }
        }
        this.keepConfirmedAssets(document);
        this.acceptDocumentBody(document);
        this.savedMeta = metaOf(document);
        this.update({
          version: document.version,
          revision: document.revision,
          meta: { ...this.savedMeta, ...this.pendingMeta },
          status:
            this.getState().status === 'conflict'
              ? 'conflict'
              : (this.latest !== null && !sameBlocks(this.latest, this.base)) || this.metaBases.size > 0
                ? 'pending'
                : 'saved',
          errorMessage: null,
          revisionNameSuggestion:
            this.confirmedName(document.version, document.revision) ?? this.state.revisionNameSuggestion,
        });
        saved = true;
      } catch (error) {
        if (await this.keepRejectedDraft(error)) {
          this.update({
            status: this.getState().status === 'conflict' ? 'conflict' : 'error',
            errorMessage: errorText(error, '문서 정보를 저장하지 못했습니다.'),
          });
          return;
        }
        // 겹친 경로를 남겨 두면 다음 저장마다 그 경로부터 다시 거절돼 본문과 댓글까지 보내지 못한다.
        if (error instanceof PathTakenError && this.pendingMeta.path === input.path)
          this.dropPendingMeta('path');
        this.update({
          meta: {
            ...this.savedMeta,
            ...Object.fromEntries(
              Object.entries(this.pendingMeta).filter(
                ([key, value]) => JSON.stringify(value) !== JSON.stringify(input[key as keyof DocumentMeta]),
              ),
            ),
          },
          status: this.getState().status === 'conflict' ? 'conflict' : 'error',
          errorMessage: errorText(error, '문서 정보를 저장하지 못했습니다.'),
        });
      }
    }).then(() => saved);
  }

  /**
   * 다른 곳에서 문서를 바꾼 뒤에 호출하며, 저장된 헤더를 다시 읽는다. 사이드바에서 다른 문서를 옮기면서 이 문서도
   * 따라 옮겨진 경우가 그 예다. 저장된 본문이 다르면 병합된 저장처럼 그 본문을 새 기준으로 삼는다. 충돌 중에는
   * 아무것도 읽지 않는다. 충돌을 해결할 때 어차피 현재 문서를 읽기 때문이다.
   */
  async refreshMeta(): Promise<void> {
    try {
      await this.refreshRemote();
    } catch (error) {
      this.update({ errorMessage: errorText(error, '문서 정보를 다시 읽지 못했습니다.') });
    }
  }

  /**
   * 저장된 문서를 이 세션에 병합한다. 방금 문서를 읽은 호출자는 두 번 읽지 않도록 그 문서를 넘긴다. 넘긴 문서를
   * 병합하지 않고 버리는 경우는 RemoteRead에 적어 두었다.
   */
  refreshRemote(read?: RemoteRead): Promise<void> {
    return this.enqueue(async () => {
      if (this.state.status === 'conflict') return;
      const document = read?.document ?? (await this.gateway.get(this.documentId));
      if (
        document.id !== this.documentId ||
        document.version < this.state.version ||
        this.getState().status === 'conflict' ||
        (read !== undefined && this.outlived(read))
      )
        return;
      this.keepConfirmedAssets(document);
      const previousBase = this.base;
      const theirs = document.blocks.map(withoutHash);
      const name = this.confirmedName(document.version, document.revision);
      if (
        document.version > this.state.version ||
        (document.version === this.finalizableVersion && document.revision > this.state.revision)
      )
        this.finalizableVersion = null;
      if (this.recordConflicts(previousBase, document, theirs)) {
        if (name !== null) this.update({ revisionNameSuggestion: name });
        return;
      }
      this.adopt(previousBase, theirs);
      this.contentBaseVersion = document.version;
      this.savedMeta = metaOf(document);
      this.update({
        version: document.version,
        revision: document.revision,
        meta: { ...this.savedMeta, ...this.pendingMeta },
        revisionNameSuggestion: name ?? this.state.revisionNameSuggestion,
      });
    });
  }

  // 최신 조회가 권한 변경 알림보다 먼저 도착할 수 있다. 선택한 버전을 반영하기 전에 초안을 보호한다.
  private async readForResolution(): Promise<AgentDocument | null> {
    try {
      const current = await this.gateway.get(this.documentId);
      if (!this.isWritable()) return null;
      if (current.permission === undefined || canEdit(current.permission)) return current;
      this.closeWrites({ permission: current.permission });
    } catch (error) {
      if (!this.isWritable()) return null;
      if (isApiError(error, 'unauthenticated')) this.closeWrites({ revoked: 'unauthenticated' });
      else if (isNotVisible(error)) this.closeWrites({ revoked: 'not_found' });
      else throw error;
    }
    return null;
  }

  // 검토하던 블록은 한쪽이 원본으로 돌아와도 자동 병합 대상으로 되돌리지 않는다.
  private reviewIds(base: readonly Block[], mine: readonly Block[], theirs: readonly Block[]): string[] {
    const ids = new Set(this.state.conflicts.map(({ blockId }) => blockId));
    for (const id of conflictingBlocks(base, mine, theirs)) ids.add(id);
    return [...ids];
  }

  private applicableChoices(
    reviewed: readonly Block[],
    submitted: readonly Block[],
    theirs: readonly Block[],
    choices: ReadonlyMap<string, ConflictChoice>,
  ) {
    const shown = new Map(this.state.conflicts.map(({ blockId, current }) => [blockId, current]));
    const latest = new Map(theirs.map((block) => [block.id, block]));
    const before = new Map(reviewed.map((block) => [block.id, block]));
    const after = new Map(submitted.map((block) => [block.id, block]));
    const applicable = new Map<string, ConflictChoice>();
    // 같은 ID라도 선택 뒤 다시 바뀐 문단을 이전 선택으로 덮어쓰지 않는다.
    for (const id of this.reviewIds(this.base, submitted, theirs)) {
      const choice = choices.get(id);
      if (
        !choice ||
        !sameBlock(before.get(id), after.get(id)) ||
        !sameBlock(shown.get(id), latest.get(id) ?? null)
      )
        return null;
      applicable.set(id, choice);
    }
    return applicable;
  }

  /** 충돌한 블록마다 사용자가 고른 쪽을 적용하고 병합 결과를 저장한다. */
  async resolveConflicts(
    choices: ReadonlyMap<string, ConflictChoice>,
    orderChoice?: ConflictChoice,
  ): Promise<{ readonly blocks: readonly Block[]; readonly outcome: SaveOutcome }> {
    if (!this.writable) return { blocks: this.currentBlocks(), outcome: 'error' };
    const reviewed = this.currentBlocks();
    const resolution: { merged: readonly Block[] | null; needsChoice: boolean } = {
      merged: null,
      needsChoice: false,
    };
    await this.enqueue(async () => {
      // 호출한 뒤 대기열이 여기 오기 전에, 또는 저장된 본문을 읽는 동안 쓰기가 닫힐 수 있다. 그러면 아무것도 읽거나
      // 바꾸지 않고, 충돌과 그 블록, 기준을 그대로 둔다.
      if (!this.isWritable()) return;
      const current = await this.readForResolution();
      if (!current || !this.isWritable()) return;
      const theirs = current.blocks.map(withoutHash);
      const submitted = this.currentBlocks();
      const orderChanged = !sameOrder(reviewed, submitted) || !sameOrder(this.state.orderConflict, theirs);
      const newOrderConflict =
        hasOrderConflict(this.base, submitted, theirs) && (orderChoice === undefined || orderChanged);
      const relevant = this.applicableChoices(reviewed, submitted, theirs, choices);
      if (newOrderConflict || !relevant) {
        this.recordConflicts(this.base, current, theirs);
        resolution.needsChoice = true;
        return;
      }
      this.keepConfirmedAssets(current);
      const merged = mergeAfterConflict(this.base, submitted, theirs, relevant, orderChoice);
      resolution.merged = merged;
      this.base = theirs;
      this.contentBaseVersion = current.version;
      this.savedMeta = metaOf(current);
      this.update({
        version: current.version,
        revision: current.revision,
        meta: { ...this.savedMeta, ...this.pendingMeta },
        status: 'pending',
        conflicts: [],
        orderConflict: null,
        revisionNameSuggestion:
          this.confirmedName(current.version, current.revision) ?? this.state.revisionNameSuggestion,
      });
    });
    const merged = resolution.merged;
    if (merged === null)
      return { blocks: this.currentBlocks(), outcome: resolution.needsChoice ? 'conflict' : 'error' };
    const outcome = await this.saveContent(merged);
    return { blocks: merged, outcome };
  }

  /** 저장된 본문을 새 기준으로 삼고, 아직 보내지 않은 편집을 그 위에 다시 얹는다. */
  private adopt(submitted: readonly Block[], server: readonly Block[]): void {
    this.base = server;
    const latest = this.latest;
    this.latest =
      latest === null || latest === submitted
        ? server
        : mergeAfterConflict(submitted, latest, server, new Map());
  }

  private recordConflicts(
    base: readonly Block[],
    document: CurrentDocument,
    theirs: readonly Block[],
  ): boolean {
    const mine = this.currentBlocks();
    const ids = this.reviewIds(base, mine, theirs);
    const orderConflict = hasOrderConflict(base, mine, theirs) ? theirs : null;
    if (ids.length === 0 && orderConflict === null) return false;
    const byId = new Map(document.blocks.map((block) => [block.id, block]));
    this.update({
      status: 'conflict',
      orderConflict,
      conflicts: ids.map((blockId) => {
        const current = byId.get(blockId);
        return {
          blockId,
          currentHash: current?.hash ?? null,
          current: current === undefined ? null : withoutHash(current),
          currentMarkdown: null,
        };
      }),
    });
    return true;
  }

  private async flushContent(attempt = 0): Promise<void> {
    if (attempt === 0) this.contentScheduled = false;
    if (!this.writable) {
      // 쓰기가 닫히면 버전이 뒤처져 실패한 저장의 재시도는 보내지 않는다. 입력은 새로 읽은 뒤에 쓰도록 남겨 둔다.
      if (attempt > 0) this.update({ status: 'pending' });
      return;
    }
    if (attempt === 0) this.editedSinceSend = false;
    const blocks = this.latest;
    if (blocks === null || this.state.status === 'conflict') return;
    if (sameBlocks(blocks, this.base)) {
      this.update({ status: this.metaBases.size > 0 ? 'pending' : 'saved', errorMessage: null });
      return;
    }
    this.update({ status: 'saving' });
    try {
      const requestedVersion = this.contentBaseVersion;
      const result = await this.gateway.saveContent(this.documentId, requestedVersion, blocks);
      if (result.kind === 'conflict') {
        // 요청이 오가는 동안 쓰기가 닫혔다. 입력을 그대로 두고 호출자가 새로 읽게 한다.
        if (!this.isWritable()) {
          this.update({ status: 'pending' });
          return;
        }
        if (attempt >= 3) throw new Error('문서가 계속 바뀌고 있습니다. 다시 저장하세요.');
        await this.rebaseContent(result.currentDocument, result.currentVersion, attempt + 1);
        return;
      }
      this.keepConfirmedAssets(result);
      const server = result.blocks.map(withoutHash);
      this.base = server;
      this.contentBaseVersion = result.version;
      if (result.version > requestedVersion) this.finalizableVersion = result.version;
      this.update({
        revision: result.revision,
        version: result.version,
        status: this.hasUnsentEdits() || this.metaBases.size > 0 ? 'pending' : 'saved',
        errorMessage: null,
        lastSavedAt: this.clock.now(),
        saveWarnings: result.warnings ?? [],
        revisionNameSuggestion:
          this.confirmedName(result.version, result.revision) ?? this.state.revisionNameSuggestion,
      });
    } catch (error) {
      await this.keepRejectedDraft(error);
      this.update({ status: 'error', errorMessage: errorText(error, '저장하지 못했습니다.') });
    }
  }

  /** 메타데이터 저장으로 버전이 올라가도 대기 중인 편집기 입력은 여전히 이전 본문을 기준으로 한다. */
  private acceptDocumentBody(document: CurrentDocument): void {
    if (this.state.status !== 'saved') return;
    const server = document.blocks.map(withoutHash);
    if (!sameBlocks(server, this.base)) this.adopt(this.base, server);
    this.contentBaseVersion = document.version;
  }

  private async saveMeta(
    patch: MetaPatch,
    baselines: ReadonlyMap<keyof DocumentMeta, { value: unknown; version: number }>,
  ): Promise<AgentDocument> {
    const base = this.savedMeta;
    try {
      const version = Math.min(this.state.version, ...[...baselines.values()].map((entry) => entry.version));
      return await this.writeMeta(version, patch);
    } catch (error) {
      if (!(error instanceof StaleDocumentError)) throw error;
      const current = error.currentDocument;
      const keys = Object.keys(patch) as (keyof DocumentMeta)[];
      const safe = keys.every(
        (key) =>
          JSON.stringify(baselines.has(key) ? baselines.get(key)?.value : base[key]) ===
            JSON.stringify(current[key]) || JSON.stringify(patch[key]) === JSON.stringify(current[key]),
      );
      if (!safe) throw error;
      // 재시도하려고 읽었을 뿐이므로 쓰기가 닫혔다면 쓸 이유가 없다. 초안, 기준, 버전을 그대로 둔다.
      if (!this.isWritable()) throw new Error(WRITES_CLOSED, { cause: error });
      this.keepConfirmedAssets(current);
      this.acceptDocumentBody(current);
      this.savedMeta = metaOf(current);
      this.update({ version: error.currentVersion, revision: current.revision });
      return this.writeMeta(error.currentVersion, patch);
    }
  }

  private async writeMeta(version: number, patch: MetaPatch): Promise<AgentDocument> {
    if (!this.isWritable()) throw new Error(WRITES_CLOSED);
    const document = await this.gateway.patch(this.documentId, version, patch);
    if (document.version > version) {
      this.finalizableVersion = document.version;
      if (
        patch.status === 'confirmed' &&
        this.savedMeta.status !== 'confirmed' &&
        document.status === 'confirmed'
      )
        this.pendingNameSuggestion = { version: document.version, revision: document.revision + 1 };
      if (
        patch.status !== undefined &&
        document.status !== 'confirmed' &&
        this.pendingNameSuggestion !== null &&
        this.pendingNameSuggestion.revision > document.revision
      )
        this.pendingNameSuggestion = null;
    }
    return document;
  }

  private async rebaseContent(current: CurrentDocument, version: number, attempt: number): Promise<void> {
    this.keepConfirmedAssets(current);
    const theirs = current.blocks.map(withoutHash);
    if (this.recordConflicts(this.base, current, theirs)) return;
    this.adopt(this.base, theirs);
    this.savedMeta = metaOf(current);
    this.contentBaseVersion = version;
    this.update({
      version,
      revision: current.revision,
      meta: { ...this.savedMeta, ...this.pendingMeta },
      revisionNameSuggestion:
        this.confirmedName(version, current.revision) ?? this.state.revisionNameSuggestion,
    });
    await this.flushContent(attempt);
  }

  dismissRevisionNameSuggestion(): void {
    this.update({ revisionNameSuggestion: null });
  }

  hasPendingRevision(): boolean {
    return this.finalizableVersion !== null;
  }

  finalizeDelay(): number {
    return Math.max(0, 30_000 - (this.clock.now().getTime() - this.lastInputAt.getTime()));
  }

  /** 본문 요청이 모두 성공한 뒤 대기 중인 웹 입력을 확정한다. */
  finalize(): Promise<void> {
    if (!this.writable) return Promise.resolve();
    return this.enqueue(async () => {
      const version = this.finalizableVersion;
      if (version === null || this.state.status !== 'saved' || !this.writable) return;
      try {
        const current = await this.gateway.finalize(this.documentId, version);
        this.keepConfirmedAssets(current);
        if (this.finalizableVersion === version) this.finalizableVersion = null;
        const suggestion = this.confirmedName(current.version, current.revision);
        this.update({
          revision: current.revision,
          revisionNameSuggestion: suggestion ?? this.state.revisionNameSuggestion,
        });
      } catch (error) {
        await this.keepRejectedDraft(error);
        this.update({ errorMessage: errorText(error, '변경 기록을 확정하지 못했습니다.') });
      }
    });
  }

  private outlived(read: RemoteRead): boolean {
    const { document } = read;
    return (
      !read.current() || (document.version === this.state.version && document.revision < this.state.revision)
    );
  }

  private confirmedName(version: number, revision: number): number | null {
    const pending = this.pendingNameSuggestion;
    if (pending === null || version < pending.version || revision < pending.revision) return null;
    this.pendingNameSuggestion = null;
    return pending.revision;
  }

  /**
   * 요청이 오가는 동안 편집이 들어왔는지 확인한다. await 뒤에 읽는 값이라 앞선 검사의 타입 좁히기에 걸리지 않게
   * 메서드로 읽는다.
   */
  private hasUnsentEdits(): boolean {
    return this.contentScheduled || this.editedSinceSend;
  }

  private enqueue(task: () => Promise<void>): Promise<void> {
    this.chain = this.chain.then(task, task);
    return this.chain;
  }

  private update(patch: Partial<EditorSessionState>): void {
    this.state = { ...this.state, ...patch };
    for (const listener of this.listeners) listener();
  }
}

export function createEditorSession(
  gateway: DocumentGateway,
  clock: Clock,
  document: AgentDocument,
): DocumentEditorSession {
  return new DocumentEditorSession(gateway, clock, document);
}
