// @vitest-environment jsdom
import { act, cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import { useState } from 'react';
import { afterEach, describe, expect, it } from 'vitest';
import { MemoryRouter } from 'react-router';
import { ServicesProvider, type Services } from '../../../../../../config/ServicesContext';
import { DocumentEditorSession } from '../../../../../../application/document/editorSession';
import type {
  DocumentGateway,
  SaveContentResult,
  SaveWarning,
} from '../../../../../../application/document/ports/DocumentGateway';
import type { Block } from '../../../../../../domain/document/block';
import type { FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { flowAnchorLocation } from '../../../../../../domain/flow/flowAnchorLocation';
import { object, records, stringValue } from '../../../../../../domain/flow/editDesign';
import type { Anchor } from '../../../../../../domain/thread/thread';
import { document as fixture, stored } from '../../../../../../test-support/fixtures';
import { DesignFlowDocument } from './DesignFlowDocument';
afterEach(cleanup);
const models: FlowDesignBlock[] = [
  {
    id: 'set0000001',
    type: 'flowDesign',
    design: { id: 'cfg', kind: 'settings', modelVersion: 4, idPrefix: 'A', nextScreen: 2, frame: 'desktop' },
  },
  {
    id: 'scr0000001',
    type: 'flowDesign',
    design: {
      id: 'form',
      kind: 'screen',
      name: '입력 폼',
      code: 'A-01',
      entry: '사이드바에서 열기',
      root: {
        id: 'root',
        kind: 'box',
        layout: { mode: 'column', gap: 8 },
        children: [{ id: 'label', kind: 'text', alias: '라벨', text: '원래 문구' }],
      },
    },
  },
  {
    id: 'stt0000001',
    type: 'flowDesign',
    design: { id: 'working', kind: 'state', name: '저장 중', screen: 'form', changes: [] },
  },
  {
    id: 'ann0000001',
    type: 'flowDesign',
    design: {
      id: 'annot',
      kind: 'annotation',
      name: '라벨 설명',
      screen: 'form',
      target: { owner: 'form', node: 'label' },
      description: '표시할 이름',
    },
  },
];
class Server {
  doc;
  warnings: readonly SaveWarning[] = [];
  constructor(blocks = models) {
    this.doc = fixture({ type: 'flow', blocks: blocks.map((b) => stored(b)) });
  }
  saveContent(_id: string, _base: number, blocks: readonly Block[]): Promise<SaveContentResult> {
    this.doc = { ...this.doc, version: this.doc.version + 1, blocks: blocks.map((b) => stored(b)) };
    return Promise.resolve({
      kind: 'saved',
      version: this.doc.version,
      revision: this.doc.revision,
      blocks: this.doc.blocks,
      warnings: this.warnings,
    });
  }
}
const services = { assets: { contentUrl: (id: string) => '/assets/' + id } } as unknown as Services;
function CommentableDesign({ session }: { session: DocumentEditorSession }) {
  const [pending, setPending] = useState<Anchor | null>(null);
  const target =
    pending?.kind === 'block' ? flowAnchorLocation(session.currentBlocks(), pending.blockId) : null;
  return (
    <DesignFlowDocument
      session={session}
      editable={false}
      onInput={() => undefined}
      onRequestComment={setPending}
      pendingComment={pending}
      commentRail={() => target && <h3>{target.name}에 댓글 쓰기</h3>}
    />
  );
}

function open(path: string, editable: boolean | 'comment', server = new Server()) {
  const session = new DocumentEditorSession(
    server as unknown as DocumentGateway,
    { now: () => new Date() },
    server.doc,
  );
  const result = render(
    <ServicesProvider services={services}>
      <MemoryRouter initialEntries={[path]}>
        {editable === 'comment' ? (
          <CommentableDesign session={session} />
        ) : (
          <DesignFlowDocument session={session} editable={editable} onInput={() => undefined} />
        )}
      </MemoryRouter>
    </ServicesProvider>,
  );
  return { session, server, ...result };
}

const panel = () => within(screen.getByRole('complementary', { name: '설명과 댓글' }));
const preview = () => within(screen.getByRole('region', { name: '화면 미리보기' }));
const palette = () => within(screen.getByRole('complementary', { name: '요소 추가' }));
const libraryFields = () => within(panel().getByRole('region', { name: '디자인 시스템 속성' }));
const themePicker = () => preview().getByRole<HTMLSelectElement>('combobox', { name: '문서 전체 테마' });
const themePreview = () => preview().getByRole<HTMLSelectElement>('combobox', { name: '테마 미리보기' });

function selectTheme(value: string) {
  fireEvent.change(themePicker(), { target: { value } });
}

function selectLibraryOption(label: string, option: string) {
  const field = libraryFields().getByRole('combobox', { name: label });
  const choice = within(field).getByRole<HTMLOptionElement>('option', { name: option });
  fireEvent.change(field, { target: { value: choice.value } });
}

function applyLibraryText(label: string, value: string) {
  const field = libraryFields().getByLabelText(label);
  fireEvent.change(field, { target: { value } });
  fireEvent.click(libraryFields().getByRole('button', { name: '적용' }));
}

function referencedScreens(): FlowDesignBlock[] {
  const via = [{ owner: 'policy', instance: 'second', component: 'card' }];
  const linkedQuery =
    '?flowScreen=scr0000002&flowState=stt0000002&flowOwner=card&flowElement=copy&flowVia=' +
    encodeURIComponent(JSON.stringify(via));
  return [
    ...models.map((block) =>
      block.design.kind === 'screen'
        ? {
            ...block,
            design: {
              ...block.design,
              description: [
                `**처리 정책**은 [알림 **설명**](${window.location.origin}/s/test/d/doc${linkedQuery})에서 확인합니다.`,
                '[정책 화면](?flowScreen=scr0000002)',
                '[사라진 상태](?flowScreen=scr0000001&flowState=stt0000002)',
                '[사라진 요소](?flowScreen=scr0000002&flowElement=missing)',
                '[다른 인스턴스](?flowScreen=scr0000002&flowState=stt0000002&flowOwner=card&flowElement=copy)',
                '[겹치는 대상](?flowScreen=scr0000002&flowScreen=scr0000001)',
                '[외부](https://docs.example/s/test/d/doc?flowScreen=scr0000002)',
                '[다른 문서](/s/test/d/other?flowScreen=scr0000002)',
                '[문서 링크](doc:other)',
                '[첨부](asset:abc)',
              ].join('\n'),
            },
          }
        : block,
    ),
    {
      id: 'cmp0000001',
      type: 'flowDesign',
      design: {
        kind: 'component',
        id: 'card',
        name: '카드',
        props: [],
        root: {
          id: 'component-root',
          kind: 'box',
          children: [{ id: 'copy', kind: 'text', text: '안내 문구' }],
        },
      },
    },
    {
      id: 'scr0000002',
      type: 'flowDesign',
      design: {
        kind: 'screen',
        id: 'policy',
        name: '알림 정책',
        code: 'A-02',
        root: {
          id: 'root',
          kind: 'box',
          layout: { mode: 'column' },
          children: [
            { id: 'first', kind: 'instance', component: 'card' },
            { id: 'second', kind: 'instance', component: 'card' },
          ],
        },
      },
    },
    {
      id: 'stt0000002',
      type: 'flowDesign',
      design: {
        kind: 'state',
        id: 'sent',
        name: '발송됨',
        screen: 'policy',
        changes: [],
        description: '처리 후 [입력 폼](?flowScreen=scr0000001)으로 돌아갑니다.',
      },
    },
    {
      id: 'ann0000002',
      type: 'flowDesign',
      design: {
        kind: 'annotation',
        id: 'second-card-note',
        name: '두 번째 카드 설명',
        description: '발송 후 안내',
        screen: 'policy',
        state: 'sent',
        target: { owner: 'card', node: 'copy', via },
      },
    },
  ];
}

describe('v4 디자인 문서 보기·편집', () => {
  it.each([
    ['disabled', '비활성화'],
    ['loading', '불러오는 중'],
  ])('%s 버튼은 주석 설명과 편집을 유지하고 상태 이동만 막는다', async (flag, label) => {
    const button = {
      id: 'label',
      kind: 'box',
      layout: { mode: 'column' },
      children: [],
      library: {
        systemId: 'homelab',
        version: '0.2.0',
        component: 'wa-button',
        text: '저장',
        props: { [flag]: true },
      },
    };
    const server = new Server(
      models.map((block): FlowDesignBlock => {
        const { design } = block;
        if (design.kind === 'screen')
          return { ...block, design: { ...design, root: { ...object(design.root), children: [button] } } };
        if (design.kind === 'annotation')
          return {
            ...block,
            design: {
              ...design,
              actions: [{ when: '클릭', mode: 'same', to: { screen: 'form', state: 'working' } }],
            },
          };
        return block;
      }),
    );
    const { session } = open('/doc', true, server);
    const buttonLayer = () => preview().getByRole('button', { name: '라벨 설명' });
    const current = () => screen.getByLabelText<HTMLSelectElement>('상태').value;
    fireEvent.click(buttonLayer());
    expect(panel().getByRole('heading', { name: '라벨 설명' })).toBeDefined();
    fireEvent.keyDown(buttonLayer(), { key: 'Enter' });
    fireEvent.keyDown(buttonLayer(), { key: ' ' });
    expect(current()).toBe('');
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    const control = libraryFields().getByRole<HTMLInputElement>('checkbox', { name: label });
    expect(control.checked).toBe(true);
    fireEvent.click(control);
    await act(async () => session.idle());
    fireEvent.click(screen.getByRole('button', { name: '보기' }));
    fireEvent.click(buttonLayer());
    expect(current()).toBe('stt0000001');
  });
  it('읽기 권한으로 화면과 상태를 옮기며 저장 없이 두 테마와 원본을 비교한다', async () => {
    const { session, server, container } = open('/doc', false, new Server(referencedScreens()));
    const original = server.doc;
    const paper = () => container.querySelector<HTMLElement>('.design-canvas')?.style.backgroundColor;
    expect(screen.queryByRole('button', { name: '편집' })).toBeNull();
    expect(paper()).toBe('');
    fireEvent.change(themePreview(), { target: { value: 'homelab@0.3.0' } });
    expect(paper()).toBe('rgb(255, 254, 250)');
    fireEvent.click(screen.getByRole('button', { name: /A-02.*알림 정책/ }));
    fireEvent.change(screen.getByLabelText('상태'), { target: { value: 'stt0000002' } });
    expect(themePreview().value).toBe('homelab@0.3.0');
    expect(paper()).toBe('rgb(255, 254, 250)');
    fireEvent.change(themePreview(), { target: { value: 'minimal@0.2.0' } });
    expect(paper()).toBe('rgb(255, 255, 255)');
    fireEvent.change(themePreview(), { target: { value: '' } });
    expect(paper()).toBe('');
    expect(screen.getByLabelText<HTMLSelectElement>('상태').value).toBe('stt0000002');
    await act(async () => session.idle());
    expect(session.getState().status).toBe('saved');
    expect(server.doc).toEqual(original);
  });

  it('테마가 필수인 부품도 원본으로 돌아가며 편집을 시작하면 미리보기를 지운다', async () => {
    const { session, server } = open('/doc', true);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    selectTheme('homelab@0.3.0');
    fireEvent.click(palette().getByRole('button', { name: '버튼 부품' }));
    applyLibraryText('표시 문구', '저장하기');
    await act(async () => session.idle());
    const original = server.doc;
    fireEvent.click(screen.getByRole('button', { name: '보기' }));
    fireEvent.change(themePreview(), { target: { value: 'minimal@0.2.0' } });
    expect(await screen.findByTitle('Minimal 0.2.0 · 저장하기')).toBeDefined();
    fireEvent.change(themePreview(), { target: { value: '' } });
    expect(await screen.findByTitle('Homelab 0.3.0 · 저장하기')).toBeDefined();
    fireEvent.change(themePreview(), { target: { value: 'minimal@0.2.0' } });
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    expect(themePicker().value).toBe('homelab@0.3.0');
    fireEvent.click(screen.getByRole('button', { name: '보기' }));
    expect(themePreview().value).toBe('');
    expect(await screen.findByTitle('Homelab 0.3.0 · 저장하기')).toBeDefined();
    await act(async () => session.idle());
    expect(server.doc).toEqual(original);
  });

  it('모든 화면과 상태에 테마 하나를 적용하고 한 번에 취소·재실행하거나 부품별 원본을 복원한다', async () => {
    const button = {
      kind: 'box',
      id: 'label',
      layout: { mode: 'column' },
      children: [],
      library: { systemId: 'homelab', version: '0.2.0', component: 'wa-button', text: '저장' },
    };
    const server = new Server(
      referencedScreens().map((block): FlowDesignBlock =>
        block.design.id === 'form'
          ? {
              ...block,
              design: { ...block.design, root: { ...object(block.design.root), children: [button] } },
            }
          : block,
      ),
    );
    const original = server.doc;
    const { session } = open(
      '/doc?flowScreen=scr0000001&flowState=stt0000001&flowElement=label',
      true,
      server,
    );
    expect(screen.queryByLabelText('문서 전체 테마')).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    expect(themePicker().selectedOptions[0]?.textContent).toBe('원본 스타일');
    expect(libraryFields().getByText('Homelab 0.2.0 · 버튼')).toBeDefined();
    expect(server.doc.version).toBe(original.version);
    selectTheme('minimal@0.2.0');
    await act(async () => session.idle());
    expect(libraryFields().getByText('Minimal 0.2.0 · 버튼')).toBeDefined();
    expect(libraryFields().getByText('원본 스타일 · Homelab 0.2.0')).toBeDefined();
    const themed = server.doc;
    expect(themed.version).toBe(original.version + 1);
    expect(themed.blocks[0]).toMatchObject({ design: { theme: { systemId: 'minimal', version: '0.2.0' } } });
    expect(themed.blocks.slice(1)).toEqual(original.blocks.slice(1));
    fireEvent.click(screen.getByRole('button', { name: /실행 취소/ }));
    await act(async () => session.idle());
    expect(server.doc.blocks).toEqual(original.blocks);
    expect(themePicker().value).toBe('');
    fireEvent.click(screen.getByRole('button', { name: /다시 실행/ }));
    await act(async () => session.idle());
    expect(server.doc.blocks).toEqual(themed.blocks);
    fireEvent.click(screen.getByRole('button', { name: /A-02.*알림 정책/ }));
    expect(themePicker().value).toBe('minimal@0.2.0');
    selectTheme('');
    await act(async () => session.idle());
    expect(server.doc.blocks).toEqual(original.blocks);
    fireEvent.click(screen.getByRole('button', { name: /A-01.*입력 폼/ }));
    fireEvent.click(screen.getByRole('button', { name: '보기' }));
    fireEvent.click(panel().getByRole('button', { name: '라벨 설명' }));
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    expect(libraryFields().getByText('Homelab 0.2.0 · 버튼')).toBeDefined();
  });

  it('테마와 무관하게 기본 16종과 공통 11종을 구분하며 원본 스타일에서 기본 요소를 넣어도 테마를 바꾸지 않는다', async () => {
    const { session, server } = open('/doc', true);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    expect(palette().queryByRole('combobox')).toBeNull();
    const choices = (name: string) =>
      within(palette().getByRole('group', { name })).getAllByRole<HTMLButtonElement>('button');
    const labels = () => [...choices('기본 요소'), ...choices('공통 부품')].map((item) => item.textContent);
    const original = labels();
    expect(choices('기본 요소')).toHaveLength(16);
    expect(choices('공통 부품')).toHaveLength(11);
    expect(choices('공통 부품').every((item) => item.disabled)).toBe(true);
    expect(palette().getByText(/문서 전체 테마를 선택하면/)).toBeDefined();
    fireEvent.click(palette().getByRole('button', { name: '버튼' }));
    await act(async () => session.idle());
    const saved = server.doc.blocks.filter((b) => b.type === 'flowDesign');
    expect(saved[0]?.design).toEqual(models[0]?.design);
    expect(records(object(saved[1]?.design.root)?.children).at(-1)).toMatchObject({
      kind: 'instance',
      component: 'wire:button',
    });
    for (const key of ['homelab@0.3.0', 'minimal@0.2.0']) {
      selectTheme(key);
      await act(async () => session.idle());
      expect(labels()).toEqual(original);
      expect(choices('공통 부품').every((item) => !item.disabled)).toBe(true);
      expect(server.doc.blocks.slice(1)).toEqual(saved.slice(1));
    }
  });

  it('테마까지 실행 취소하면 복사한 공통 부품을 붙여넣을 때 테마 선택을 안내하고 다시 실행 이력을 유지한다', async () => {
    const { session, server } = open('/doc', true);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    const press = (key: string) =>
      fireEvent.keyDown(screen.getByLabelText('요소 편집 캔버스'), { key, ctrlKey: true });
    selectTheme('homelab@0.3.0');
    fireEvent.click(palette().getByRole('button', { name: '배지' }));
    press('c');
    press('z');
    press('z');
    await act(async () => session.idle());
    const original = server.doc;
    expect(themePicker().value).toBe('');
    press('v');
    await act(async () => session.idle());
    expect(screen.getByText(/공통 부품을 사용하려면 문서 전체 테마를 선택하세요/)).toBeDefined();
    expect(server.doc).toEqual(original);
    press('y');
    press('v');
    await act(async () => session.idle());
    expect(themePicker().value).toBe('homelab@0.3.0');
    const saved = server.doc.blocks.filter((b) => b.type === 'flowDesign');
    expect(records(object(saved[1]?.design.root)?.children).at(-1)?.library).toEqual({
      component: 'wa-badge',
      text: '배지',
    });
  });

  it('테마를 바꿔도 부품과 한글 선택값을 저장하고 기존 주석은 보존한다', async () => {
    const first = open('/doc', true);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    expect([...themePicker().options].map((item) => item.value)).toEqual([
      '',
      'homelab@0.3.0',
      'minimal@0.2.0',
    ]);
    selectTheme('homelab@0.3.0');
    expect(themePicker().selectedOptions[0]?.textContent).toBe('Homelab 0.3.0');
    fireEvent.click(palette().getByRole('button', { name: '버튼 부품' }));
    applyLibraryText('표시 문구', '편집 마치기');
    selectLibraryOption('의미', '브랜드');
    selectLibraryOption('모양', '배경 없음');
    selectLibraryOption('크기', '작게');
    fireEvent.click(libraryFields().getByRole('checkbox', { name: '비활성화' }));
    selectTheme('minimal@0.2.0');
    expect(themePicker().selectedOptions[0]?.textContent).toBe('Minimal 0.2.0');
    expect(
      within(themePicker()).getByRole<HTMLOptionElement>('option', { name: /공통 부품 사용 중/ }).disabled,
    ).toBe(true);
    expect(libraryFields().getByText('Minimal 0.2.0 · 버튼')).toBeDefined();
    expect(palette().getByRole('button', { name: '자동 줄바꿈 배치' })).toBeDefined();
    expect(palette().getByRole('button', { name: '카드' })).toBeDefined();
    fireEvent.click(palette().getByRole('button', { name: '한 줄 입력' }));
    expect(libraryFields().queryByLabelText('표시 문구')).toBeNull();
    applyLibraryText('입력 예시', '이름');
    await act(async () => first.session.idle());
    const saved = first.server.doc.blocks.filter((b) => b.type === 'flowDesign');
    const children = records(object(saved[1]?.design.root)?.children);
    expect(saved[0]?.design.theme).toEqual({ systemId: 'minimal', version: '0.2.0' });
    expect(children[1]?.library).toEqual({
      component: 'wa-button',
      text: '편집 마치기',
      props: { variant: 'brand', appearance: 'plain', size: 's', disabled: true },
    });
    expect(children[2]?.library).toEqual({
      component: 'wa-input',
      props: { placeholder: '이름' },
    });
    expect(saved[3]?.id).toBe('ann0000001');
    expect(saved[3]?.design).toEqual(models[3]?.design);
    expect(saved[4]).toMatchObject({
      id: children[1]?.id,
      design: { kind: 'annotation', target: { owner: 'form', node: children[1]?.id } },
    });
    first.unmount();
    open('/doc?flowScreen=scr0000001&flowElement=' + stringValue(children[1]?.id), true, first.server);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    expect(themePicker().value).toBe('minimal@0.2.0');
    expect(libraryFields().getByLabelText<HTMLInputElement>('표시 문구').value).toBe('편집 마치기');
    expect(libraryFields().getByRole<HTMLOptionElement>('option', { name: '브랜드' }).selected).toBe(true);
  });

  it('테마를 바꾼 뒤에도 자식을 받는 부품에만 다른 부품을 넣고 화면의 주석 대상으로 유지한다', async () => {
    const { session, server } = open('/doc', true);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    selectTheme('minimal@0.2.0');
    fireEvent.click(palette().getByRole('button', { name: '자동 줄바꿈 배치' }));
    expect(panel().queryByLabelText('자식 간격 (px)')).toBeNull();
    selectLibraryOption('가로 정렬', '사이 간격 균등');
    selectTheme('homelab@0.3.0');
    fireEvent.click(palette().getByRole('checkbox', { name: '선택한 부품 안에 추가' }));
    fireEvent.click(palette().getByRole('button', { name: '버튼 부품' }));
    expect(palette().queryByRole('checkbox', { name: '선택한 부품 안에 추가' })).toBeNull();
    await act(async () => session.idle());
    const saved = server.doc.blocks.filter((b) => b.type === 'flowDesign');
    const children = records(object(saved[1]?.design.root)?.children);
    expect(children).toHaveLength(2);
    expect(children[1]?.library).toEqual({
      component: 'hl-cluster',
      props: { justify: 'between' },
    });
    const button = records(children[1]?.children)[0];
    expect(button?.library).toEqual({ component: 'wa-button', text: '버튼' });
    expect(button?.position).toBeUndefined();
    expect(button?.children).toEqual([]);
    expect(saved.at(-1)?.design.target).toEqual({ owner: 'form', node: button?.id });
  });

  it('선택한 상태에서 시스템 기본값으로 돌려도 원래 화면의 부품과 설명을 바꾸지 않는다', async () => {
    const first = open('/doc', true);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    selectTheme('homelab@0.3.0');
    fireEvent.click(palette().getByRole('button', { name: '버튼 부품' }));
    selectLibraryOption('의미', '브랜드');
    await act(async () => first.session.idle());
    const before = first.server.doc.blocks.filter((b) => b.type === 'flowDesign');
    const id = stringValue(records(object(before[1]?.design.root)?.children)[1]?.id);
    first.unmount();
    const path = '/doc?flowScreen=scr0000001&flowElement=' + id + '&flowState=stt0000001';
    const second = open(path, true, first.server);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    selectLibraryOption('의미', '시스템 기본값');
    applyLibraryText('표시 문구', '저장 중');
    await act(async () => second.session.idle());
    const after = first.server.doc.blocks.filter((b) => b.type === 'flowDesign');
    expect(after[1]).toEqual(before[1]);
    expect(after[4]).toEqual(before[4]);
    const target = { owner: 'form', node: id };
    expect(after[2]?.design.changes).toEqual([
      { op: 'mask', path: 'library.props.variant', target },
      { op: 'leaf', path: 'library.text', value: '저장 중', target },
    ]);
  });

  it('다른 세션에 복사한 화면·상태·요소 링크를 재현하고 읽기 권한에 맞게 편집을 숨긴다', async () => {
    const clipboard = {
      content: '',
      writeText(v: string) {
        this.content = v;
        return Promise.resolve();
      },
    };
    const existing = Object.getOwnPropertyDescriptor(navigator, 'clipboard');
    Object.defineProperty(navigator, 'clipboard', { value: clipboard, configurable: true });
    try {
      const first = open('/s/test/d/doc', true);
      fireEvent.change(screen.getByLabelText('상태'), { target: { value: 'stt0000001' } });
      expect(screen.queryByRole('heading', { name: '레이어' })).toBeNull();
      fireEvent.click(
        within(screen.getByRole('complementary', { name: '설명과 댓글' })).getByRole('button', {
          name: '라벨 설명',
        }),
      );
      fireEvent.click(screen.getByRole('button', { name: '요소 링크 복사' }));
      await waitFor(() => expect(clipboard.content).toContain('flowElement=label'));
      const url = new URL(clipboard.content);
      expect(url.searchParams.get('flowScreen')).toBe('scr0000001');
      expect(url.searchParams.get('flowState')).toBe('stt0000001');
      fireEvent.click(screen.getByRole('button', { name: '설명 참조 복사' }));
      await waitFor(() => expect(clipboard.content).toBe(`[설명 보기](${url.search})`));
      first.unmount();
      open(url.pathname + url.search, false);
      expect(screen.getByRole('heading', { name: '라벨 설명' })).toBeDefined();
      expect(screen.getByLabelText<HTMLSelectElement>('상태').value).toBe('stt0000001');
      expect(screen.queryByRole('button', { name: '편집' })).toBeNull();
      expect(screen.queryByLabelText('문서 전체 테마')).toBeNull();
      expect(screen.queryByRole('button', { name: '마크업 가져오기' })).toBeNull();
    } finally {
      if (existing) Object.defineProperty(navigator, 'clipboard', existing);
      else Reflect.deleteProperty(navigator, 'clipboard');
    }
  });
  it('화면 버튼과 요소 설명이 같은 화면·상태를 가리키며 패널을 다시 여는 동안 문서를 수정하지 않는다', () => {
    const { server } = open('/doc', true);
    const originalVersion = server.doc.version;
    const strip = screen.getByRole('navigation', { name: '화면 목록' });
    expect(within(strip).getByRole('button', { name: /A-01.*입력 폼/, pressed: true })).toBeDefined();
    expect(screen.queryByRole('combobox', { name: '화면' })).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: '패널 접기' }));
    expect(screen.queryByRole('complementary', { name: '설명과 댓글' })).toBeNull();
    expect(screen.getByRole('button', { name: '설명·댓글' })).toBeDefined();
    fireEvent.click(screen.getByRole('button', { name: '설명·댓글' }));
    fireEvent.click(
      within(screen.getByRole('complementary', { name: '설명과 댓글' })).getByRole('button', {
        name: '라벨 설명',
      }),
    );
    expect(screen.getByRole('heading', { name: '라벨 설명' })).toBeDefined();
    fireEvent.click(screen.getByRole('button', { name: /화면 설명으로/ }));
    expect(screen.getByRole('heading', { name: '주요 요소 1' })).toBeDefined();
    expect(server.doc.version).toBe(originalVersion);
  });
  it('상태의 텍스트를 편집한 뒤 새 세션에서 기본값과 상태값을 각각 읽는다', async () => {
    const path = '/s/test/d/doc?flowScreen=scr0000001&flowState=stt0000001&flowElement=label';
    const first = open(path, true);
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    const field = screen.getByLabelText('텍스트');
    fireEvent.change(field, { target: { value: '상태의 문구' } });
    const form = field.closest('form');
    if (!form) throw Error('텍스트 입력 폼이 없습니다.');
    fireEvent.click(within(form).getByRole('button', { name: '적용' }));
    await act(async () => {
      await first.session.idle();
    });
    const saved = first.server.doc.blocks.filter((b) => b.type === 'flowDesign');
    expect(saved[1]?.design).toEqual(models[1]?.design);
    expect(saved[2]?.design.changes).toEqual([
      { op: 'leaf', path: 'text', value: '상태의 문구', target: { owner: 'form', node: 'label' } },
    ]);
    first.unmount();
    open(path, false, first.server);
    expect(screen.getByText('상태의 문구')).toBeDefined();
    fireEvent.change(screen.getByLabelText('상태'), { target: { value: '' } });
    expect(screen.getByText('원래 문구')).toBeDefined();
  });

  it('재사용 경고를 받은 저장을 완료하고 다음 저장 결과로 경고를 갱신한다', async () => {
    const { session, server } = open('/s/test/d/doc', true);
    const updated = (name: string) =>
      models.map((b) => (b.design.kind === 'screen' ? { ...b, design: { ...b.design, name } } : b));
    server.warnings = [
      { blockId: 'scr0000001', code: 'useComponent', detail: '부품 원본 card/root를 재사용하세요.' },
    ];

    await act(async () => expect(await session.saveContent(updated('수정한 폼'))).toBe('saved'));
    fireEvent.click(screen.getByText('저장 경고 1건'));
    expect(screen.getByText('부품 원본 card/root를 재사용하세요.')).toBeDefined();

    server.warnings = [];
    await act(async () => expect(await session.saveContent(updated('다시 수정한 폼'))).toBe('saved'));
    expect(screen.queryByText('저장 경고 1건')).toBeNull();
  });

  it('같은 상태의 요소 설명을 뒤로와 앞으로 복원하고 보기의 Esc로 상태 설명에 돌아간다', () => {
    const { server } = open(
      '/doc?flowScreen=scr0000001&flowState=stt0000001',
      false,
      new Server([
        ...models.map((b) =>
          b.design.kind === 'screen'
            ? {
                ...b,
                design: {
                  ...b.design,
                  root: {
                    id: 'root',
                    kind: 'box',
                    children: [
                      { id: 'label', kind: 'text', text: '라벨' },
                      { id: 'hint', kind: 'text', text: '힌트' },
                    ],
                  },
                },
              }
            : b,
        ),
        {
          id: 'ann0000003',
          type: 'flowDesign',
          design: {
            kind: 'annotation',
            id: 'hint-note',
            name: '힌트 설명',
            screen: 'form',
            target: { owner: 'form', node: 'hint' },
          },
        },
      ]),
    );
    const version = server.doc.version;
    const back = () => preview().getByRole<HTMLButtonElement>('button', { name: '뒤로' });
    const label = preview().getByRole('button', { name: '라벨 설명' });
    fireEvent.mouseOver(label);
    fireEvent.pointerDown(label, { clientX: 10, clientY: 10, buttons: 1 });
    fireEvent.pointerMove(label, { clientX: 30, clientY: 10, buttons: 1 });
    fireEvent.click(label, { detail: 1, clientX: 30, clientY: 10 });
    expect(panel().getByRole('heading', { name: '저장 중' })).toBeDefined();
    expect(back().disabled).toBe(true);
    fireEvent.pointerDown(label, { clientX: 10, clientY: 10, buttons: 1 });
    fireEvent.click(label);
    fireEvent.click(preview().getByRole('button', { name: '힌트 설명' }));
    expect(panel().getByRole('heading', { name: '힌트 설명' })).toBeDefined();
    fireEvent.click(back());
    expect(panel().getByRole('heading', { name: '라벨 설명' })).toBeDefined();
    fireEvent.click(preview().getByRole('button', { name: '앞으로' }));
    const statePicker = screen.getByLabelText<HTMLSelectElement>('상태');
    fireEvent.keyDown(statePicker, { key: 'Escape' });
    expect(panel().getByRole('heading', { name: '힌트 설명' })).toBeDefined();
    fireEvent.click(panel().getByRole('button', { name: '댓글 0' }));
    fireEvent.keyDown(document.body, { key: 'Escape' });
    expect(panel().getByRole('heading', { name: '저장 중' })).toBeDefined();
    fireEvent.keyDown(document.body, { key: 'Escape' });
    fireEvent.click(back());
    expect(panel().getByRole('heading', { name: '힌트 설명' })).toBeDefined();
    expect(statePicker.value).toBe('stt0000001');
    expect(server.doc.version).toBe(version);
  });

  it('같은 문서만 설명 버튼으로 열고 정확한 상태의 인스턴스와 출발 설명을 복원한다', () => {
    const { server } = open('/s/test/d/doc', false, new Server(referencedScreens()));
    const version = server.doc.version;
    const reference = panel().getByRole('button', { name: '알림 설명' });
    expect(within(reference).getByText('설명').tagName).toBe('STRONG');
    for (const name of ['사라진 상태', '사라진 요소', '다른 인스턴스', '겹치는 대상'])
      expect(panel().getByRole<HTMLButtonElement>('button', { name }).disabled).toBe(true);
    for (const name of ['외부', '다른 문서'])
      expect(panel().getByRole('link', { name }).getAttribute('target')).toBe('_blank');
    expect(panel().getByRole('link', { name: '문서 링크' }).getAttribute('href')).toBe('/d/other');
    expect(panel().getByRole('link', { name: '첨부' }).getAttribute('href')).toBe('/assets/abc');
    fireEvent.click(reference);
    const heading = panel().getByRole('heading', { name: '두 번째 카드 설명' });
    expect(document.activeElement).toBe(heading);
    expect(screen.getByLabelText<HTMLSelectElement>('상태').value).toBe('stt0000002');
    fireEvent.click(preview().getByRole('button', { name: '뒤로' }));
    expect(panel().getByRole('heading', { name: '입력 폼' })).toBeDefined();
    fireEvent.click(preview().getByRole('button', { name: '앞으로' }));
    expect(panel().getByRole('heading', { name: '두 번째 카드 설명' })).toBeDefined();
    fireEvent.click(panel().getByRole('button', { name: /화면 설명으로/ }));
    fireEvent.click(panel().getByRole('button', { name: '입력 폼' }));
    fireEvent.click(panel().getByRole('button', { name: '정책 화면' }));
    expect(panel().getByRole('heading', { name: '알림 정책' })).toBeDefined();
    fireEvent.click(preview().getByRole('button', { name: '뒤로' }));
    expect(panel().getByRole('heading', { name: '입력 폼' })).toBeDefined();
    expect(server.doc.version).toBe(version);
  });

  it('상태 진입을 저장하고 비우면 기본 화면의 진입으로 복귀한다', async () => {
    const path = '/doc?flowScreen=scr0000001&flowState=stt0000001';
    const first = open(path, true);
    expect(panel().getByText(/기본 화면 따름/).parentElement?.textContent).toBe(
      '사이드바에서 열기 (기본 화면 따름)',
    );
    async function applyEntry(value: string, session: DocumentEditorSession) {
      const field = panel().getByLabelText('상태 진입 경로');
      const form = field.closest('form');
      if (!form) throw Error('상태 진입 경로 입력 폼이 없습니다.');
      fireEvent.change(field, { target: { value } });
      fireEvent.click(within(form).getByRole('button', { name: '적용' }));
      await act(async () => session.idle());
    }
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    await applyEntry('저장 버튼 누르기', first.session);
    first.unmount();
    const second = open(path, true, first.server);
    expect(panel().getByText('저장 버튼 누르기')).toBeDefined();
    expect(panel().queryByText(/기본 화면 따름/)).toBeNull();
    fireEvent.click(screen.getByRole('button', { name: '편집' }));
    await applyEntry('', second.session);
    fireEvent.click(screen.getByRole('button', { name: '보기' }));
    expect(panel().getByText(/기본 화면 따름/).parentElement?.textContent).toBe(
      '사이드바에서 열기 (기본 화면 따름)',
    );
    expect(
      second.server.doc.blocks.find((b) => b.type === 'flowDesign' && b.design.kind === 'state'),
    ).toEqual(expect.objectContaining({ design: models[2]?.design }));
    fireEvent.change(screen.getByLabelText('상태'), { target: { value: '' } });
    expect(panel().getByText('사이드바에서 열기')).toBeDefined();
    expect(panel().queryByText(/기본 화면 따름/)).toBeNull();
  });
  it('저장 블록 ID로 댓글을 열고 잘못된 상태 링크는 다른 상태를 대신 보여주지 않는다', () => {
    const view = open('/doc?flowScreen=scr0000001&flowElement=label', 'comment');
    fireEvent.click(screen.getByRole('button', { name: '요소에 댓글 달기' }));
    expect(panel().getByRole('button', { name: '댓글 0' }).getAttribute('aria-pressed')).toBe('true');
    expect(panel().getByRole('heading', { name: '라벨 설명에 댓글 쓰기' })).toBeDefined();
    view.unmount();
    open('/doc?flowScreen=scr0000001&flowState=wrong', false);
    expect(screen.getByRole('alert').textContent).toContain('찾을 수 없습니다');
    expect(screen.queryByText('원래 문구')).toBeNull();
  });
});
