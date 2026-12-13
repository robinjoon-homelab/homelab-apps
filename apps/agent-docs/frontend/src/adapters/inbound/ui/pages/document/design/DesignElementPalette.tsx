import { useState, type ReactNode } from 'react';
import type { FlowKind } from '../../../../../../domain/document/block';
import type { FlowDesignBlock } from '../../../../../../domain/document/designBlock';
import { designAddressKey, type DesignAddress } from '../../../../../../domain/flow/designAddress';
import { KINDS, type Rect } from '../../../../../../domain/flow/flow';
import { stringValue } from '../../../../../../domain/flow/editDesign';
import { addDesignElement, type LibraryElement } from '../../../../../../domain/flow/addDesignElement';
import { randomBlockId } from '../../../editor/ids';
import { FlowIcon } from '../FlowIcon';
import type { DesignMutation } from './useDesignEditHistory';
import type { DesignLocation } from './designLocation';
import { designSystems, type DesignSystem, type DesignSystemComponent } from './designSystemCatalog';

function systemKey(system: DesignSystem) {
  return system.systemId + '@' + system.version;
}

function libraryElement(
  { systemId, version }: DesignSystem,
  component: string,
  { label, content }: DesignSystemComponent,
): LibraryElement {
  const heights: Record<string, number> = { 'wa-input': 100, 'wa-textarea': 160, 'wa-callout': 84 };
  return {
    label,
    height: heights[component] ?? (content === 'children' ? 120 : 44),
    library: { systemId, version, component, ...(content === 'text' ? { text: label } : {}) },
  };
}

function selectedRect(
  anchor: Element,
  selected: DesignAddress | undefined,
  frameWidth: number,
): Rect | undefined {
  const canvas = anchor.closest('.design-document')?.querySelector<HTMLElement>('.design-canvas');
  if (!canvas || !selected) return;
  const key = designAddressKey(selected);
  const layer = [...canvas.querySelectorAll<HTMLElement>('[data-design-node]')].find(
    (el) =>
      el.dataset.designAddress === key ||
      el.dataset.designSourceAddress === key ||
      el.dataset.designMountKeys?.split('\n').includes(key),
  );
  const root = canvas.querySelector<HTMLElement>('[data-design-node]');
  if (!layer || !root || layer === root) return;
  const bounds = root.getBoundingClientRect(),
    area = layer.getBoundingClientRect(),
    scale = canvas.getBoundingClientRect().width / frameWidth;
  if (!scale) return;
  return {
    x: Math.round((area.x - bounds.x) / scale),
    y: Math.round((area.y - bounds.y) / scale),
    w: Math.round(area.width / scale),
    h: Math.round(area.height / scale),
  };
}

export function DesignElementPalette({
  screen,
  state,
  selected,
  container,
  frame,
  mutate,
  go,
  children,
}: {
  screen: FlowDesignBlock;
  state?: FlowDesignBlock;
  selected?: DesignAddress;
  container?: DesignAddress;
  frame: { width: number; height: number };
  mutate: DesignMutation;
  go: (location: DesignLocation) => void;
  children?: ReactNode;
}) {
  const [selectedSystem, setSelectedSystem] = useState('');
  const [inside, setInside] = useState<string>();
  const system = designSystems.find((item) => systemKey(item) === selectedSystem);
  const containerKey = container && designAddressKey(container);
  const parent = system && inside === containerKey ? container : undefined;
  const choices = system
    ? Object.entries(system.components).map(([key, part]) => ({
        key,
        kind: libraryElement(system, key, part),
        label: part.label,
      }))
    : (Object.entries(KINDS) as [FlowKind, string][]).map(([kind, label]) => ({ key: kind, kind, label }));
  function add(kind: FlowKind | LibraryElement, button: HTMLElement) {
    const placement = parent ? undefined : selectedRect(button, selected, frame.width);
    let address: DesignAddress | undefined;
    const error = mutate((bs) => {
      const result = addDesignElement(
        bs,
        {
          screen: stringValue(screen.design.id),
          state: state ? stringValue(state.design.id) : undefined,
          container: parent,
        },
        kind,
        frame,
        placement,
        randomBlockId,
      );
      address = result.target;
      return result.blocks;
    });
    if (!error && address) go({ screen: screen.id, state: state?.id, address });
  }
  return (
    <aside className="flow-palette" aria-label="요소 추가">
      <strong>요소 추가</strong>
      <label className="design-field">
        디자인 시스템
        <select value={selectedSystem} onChange={(e) => setSelectedSystem(e.target.value)}>
          <option value="">기본 요소</option>
          {designSystems.map((item) => (
            <option key={systemKey(item)} value={systemKey(item)}>
              {item.label} {item.version}
            </option>
          ))}
        </select>
      </label>
      {system && container && (
        <label className="design-checkbox">
          <input
            type="checkbox"
            checked={!!parent}
            onChange={(e) => setInside(e.target.checked ? containerKey : undefined)}
          />
          선택한 부품 안에 추가
        </label>
      )}
      {choices.map(({ key, kind, label }) => (
        <button type="button" key={key} onClick={(e) => add(kind, e.currentTarget)}>
          <FlowIcon name="plus" size={13} />
          {label}
        </button>
      ))}
      {parent ? (
        <p>선택한 부품의 마지막 자식으로 넣습니다.</p>
      ) : (
        <p>
          선택한 요소 아래 12px에, 없으면 가로 가운데·세로 1/3에 놓입니다. 상단 바는 맨 위. 놓은 뒤 끌어서
          옮기세요.
        </p>
      )}
      {children}
    </aside>
  );
}
