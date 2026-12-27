import { stages } from '../../../domain/flow/words';
import type { InputType, Kit, Part } from '../../../domain/kit/kit';
import type { Connection } from '../../../domain/shared/connection';
import type { Space, SpaceSummary } from '../../../domain/space/space';
import type { AnchorTarget, PlacedThread, Thread, ThreadStatus } from '../../../domain/thread/thread';
import { Reader, readList } from './json';
import { partStates, readAuthor, readInput } from './readFlow';

const inputTypes: Readonly<Record<InputType, true>> = { TEXT: true, FLAG: true, CHOICE: true, IMAGE: true };
const statuses: Readonly<Record<ThreadStatus, true>> = { OPEN: true, ANSWERED: true, RESOLVED: true };
const targets: Readonly<Record<AnchorTarget, true>> = { SAME: true, CHANGED: true, DELETED: true };

export function readSpaces(value: unknown): readonly SpaceSummary[] {
  return readList(value, 'spaces', (space) => ({
    id: space.text('id'),
    slug: space.text('slug'),
    name: space.text('name'),
    flows: space.number('flows', 0),
    release: space.maybeNumber('release'),
    ...threadCounts(space),
  }));
}

export function readSpace(value: unknown): Space {
  const space = Reader.of(value, 'space');
  return {
    id: space.text('id'),
    slug: space.text('slug'),
    name: space.text('name'),
    remotes: space.texts('remotes'),
    release: space.maybeNumber('release'),
    draftChanged: space.flag('draftChanged'),
    flows: space.list('flows', (flow) => ({
      id: flow.text('id'),
      path: flow.text('path', ''),
      title: flow.text('title'),
      stage: flow.oneOf('stage', stages),
      version: flow.number('version'),
      updatedAt: flow.text('updatedAt'),
      updatedBy: readAuthor(flow, 'updatedBy'),
      ...threadCounts(flow),
    })),
  };
}

function threadCounts(source: Reader) {
  return {
    openThreads: source.number('openThreads', 0),
    answeredThreads: source.number('answeredThreads', 0),
  };
}

export function readKit(value: unknown): Kit {
  const kit = Reader.of(value, 'kit');
  return {
    version: typeof kit.raw('version') === 'number' ? kit.number('version') : 'draft',
    releases: kit.list('releases', (release) => ({
      version: release.number('version'),
      at: release.text('at'),
      by: readAuthor(release, 'by'),
    })),
    tokens: kit.list('tokens', (token) => ({
      name: token.text('name'),
      kind: token.text('kind'),
      value: token.text('value', ''),
      usage: token.text('usage', ''),
    })),
    parts: kit.list('parts', readPart),
  };
}

function readPart(part: Reader): Part {
  const id = part.text('id');
  return {
    id,
    name: part.text('name', id),
    role: part.text('role'),
    whenToUse: part.text('whenToUse', ''),
    whenNotToUse: part.text('whenNotToUse', ''),
    states: Object.keys(partStates).filter((state) => part.texts('states').includes(state)) as Part['states'],
    inputs: part.list('inputs', (input) => ({
      name: input.text('name'),
      type: input.oneOf('type', inputTypes),
      options: input.texts('options'),
      required: input.flag('required'),
      default: readInput(input.raw('default')),
    })),
    slots: part.list('slots', (slot) => ({ name: slot.text('name'), accepts: slot.texts('accepts') })),
    look: part.has('look') ? readLook(part.object('look')) : undefined,
  };
}

function readLook(look: Reader) {
  return { html: look.text('html', ''), css: look.text('css', '') };
}

export function readThreads(value: unknown): readonly Thread[] {
  return readList(value, 'threads', threadOf);
}

export function readPlacedThreads(value: unknown): readonly PlacedThread[] {
  return readList(value, 'answered', (placed) => {
    const flow = placed.object('flow');
    const space = placed.object('space');
    return {
      thread: threadOf(placed.object('thread')),
      flow: { id: flow.text('id'), title: flow.text('title') },
      space: { slug: space.text('slug'), name: space.text('name') },
    };
  });
}

export function readThread(value: unknown): Thread {
  return threadOf(Reader.of(value, 'thread'));
}

function threadOf(thread: Reader): Thread {
  const anchor = thread.object('anchor');
  return {
    id: thread.text('id'),
    status: thread.oneOf('status', statuses, 'OPEN'),
    anchor: {
      version: anchor.number('version'),
      node: anchor.maybeText('node'),
      el: anchor.maybeText('el'),
    },
    target: thread.oneOf('target', targets, 'SAME'),
    answers: thread.numbers('answers'),
    comments: thread.list('comments', (comment) => ({
      id: comment.text('id'),
      by: readAuthor(comment, 'by') ?? { login: '' },
      at: comment.text('at'),
      editedAt: comment.maybeText('editedAt'),
      body: comment.text('body', ''),
    })),
  };
}

export function readConnections(value: unknown): readonly Connection[] {
  return readList(value, 'connections', (connection) => ({
    id: connection.text('id'),
    clientName: connection.text('clientName'),
    clientHost: connection.maybeText('clientHost'),
    permission: connection.text('permission'),
    spaces: connection.has('spaces') ? connection.texts('spaces') : undefined,
    createdAt: connection.text('createdAt'),
    lastUsedAt: connection.maybeText('lastUsedAt'),
    expiresAt: connection.text('expiresAt'),
    revokedAt: connection.maybeText('revokedAt'),
  }));
}
