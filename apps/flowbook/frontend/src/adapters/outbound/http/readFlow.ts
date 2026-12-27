import type {
  Body,
  Exemption,
  Finding,
  Flow,
  FlowElement,
  FlowNode,
  FlowVersion,
  PartUse,
  Transition,
} from '../../../domain/flow/flow';
import {
  frames,
  nodeKinds,
  openings,
  outcomes,
  screenContents,
  stages,
  stateKinds,
  triggers,
} from '../../../domain/flow/words';
import type { Author, InputValue, PartState } from '../../../domain/kit/kit';
import { Reader, readList } from './json';

export const partStates: Readonly<Record<PartState, true>> = {
  DEFAULT: true,
  DISABLED: true,
  ERROR: true,
  BUSY: true,
  SELECTED: true,
};

export function readFlow(value: unknown): Flow {
  const flow = Reader.of(value, 'flow');
  const space = flow.object('space');
  const version = flow.number('version');
  return {
    id: flow.text('id'),
    space: { slug: space.text('slug'), name: space.text('name') },
    path: flow.text('path', ''),
    title: flow.text('title'),
    version,
    latest: flow.number('latest', version),
    stage: flow.oneOf('stage', stages),
    release: flow.maybeNumber('release'),
    frame: flow.oneOf('frame', frames, 'DESKTOP'),
    gaps: flow.list('gaps', readFinding),
    remaining: flow.list('remaining', readFinding),
    violations: flow.list('violations', readFinding),
    warnings: flow.list('warnings', readFinding),
    nodes: flow.list('nodes', readNode),
    bodies: new Map(flow.entries('bodies').map(([node, body]) => [node, readBody(Reader.of(body, node))])),
  };
}

export function readVersions(value: unknown): readonly FlowVersion[] {
  return readList(value, 'versions', (version) => ({
    version: version.number('version'),
    summary: version.text('summary', ''),
    by: readAuthor(version, 'by'),
    at: version.text('at'),
  }));
}

export function readAuthor(source: Reader, name: string): Author | undefined {
  if (!source.has(name)) return undefined;
  const author = source.object(name);
  return { login: author.text('login'), client: author.maybeText('client') };
}

function readFinding(finding: Reader): Finding {
  return { rule: finding.text('rule'), at: finding.texts('at'), values: finding.texts('values') };
}

function readNode(node: Reader): FlowNode {
  return {
    id: node.text('id'),
    kind: node.oneOf('kind', nodeKinds),
    name: node.text('name', node.text('id')),
    purpose: node.text('purpose', ''),
    content: node.oneOf('content', screenContents, 'NONE'),
    screen: node.maybeText('screen'),
    state: node.maybeOneOf('state', stateKinds),
    frame: node.maybeOneOf('frame', frames),
    needs: node.texts('needs'),
    skips: node.list('skips', (skip) => ({ rule: skip.text('rule'), reason: skip.text('reason', '') })),
    go: node.list('go', readTransition),
  };
}

function readTransition(transition: Reader): Transition {
  return {
    id: transition.text('id'),
    to: transition.text('to'),
    by: transition.oneOf('by', triggers, 'USER'),
    label: transition.text('label', ''),
    on: transition.oneOf('on', outcomes, 'NEXT'),
    condition: transition.maybeText('if'),
    open: transition.oneOf('open', openings, 'PAGE'),
  };
}

function readBody(body: Reader): Body {
  return {
    elements: body.list('elements', readElement),
    parts: body.number('parts', 0),
    pieces: body.number('pieces', 0),
  };
}

function readElement(element: Reader): FlowElement {
  const placed = { el: element.text('el'), go: element.texts('go'), hidden: element.flag('hidden') };
  return element.has('exception')
    ? { ...placed, ...readExemption(element.object('exception')) }
    : { ...placed, ...readPartUse(element) };
}

function readExemption(exception: Reader): Omit<Exemption, 'el' | 'go' | 'hidden'> {
  return {
    type: 'exception',
    reason: exception.text('reason', ''),
    tried: exception.texts('tried'),
    pieces: exception.list('pieces', (piece) => ({
      kind: piece.text('kind'),
      content: piece.text('content', ''),
    })),
  };
}

function readPartUse(element: Reader): Omit<PartUse, 'el' | 'go' | 'hidden'> {
  const slots = element
    .entries('slots')
    .map(([name, children]) => [name, readList(children, name, readElement)]);
  return {
    type: 'part',
    part: element.text('part'),
    state: element.oneOf('state', partStates, 'DEFAULT'),
    inputs: Object.fromEntries(
      element
        .entries('inputs')
        .map(([name, value]) => [name, readInput(value)])
        .filter(([, value]) => value !== undefined),
    ) as Record<string, InputValue>,
    slots: Object.fromEntries(slots) as Record<string, readonly FlowElement[]>,
    stay: element.maybeText('stay'),
    repeat: element.flag('repeat'),
  };
}

export function readInput(value: unknown): InputValue | undefined {
  if (value === undefined || value === null) return undefined;
  return typeof value === 'string' || typeof value === 'boolean'
    ? value
    : { asset: Reader.of(value, 'input').text('asset') };
}
