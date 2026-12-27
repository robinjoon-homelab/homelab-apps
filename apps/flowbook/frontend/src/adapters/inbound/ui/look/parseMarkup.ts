import type { ParsedElement } from '../../../../domain/look/markup';

const SVG = 'http://www.w3.org/2000/svg';

/**
 * 에이전트가 쓴 HTML을 읽기만 한다. DOMParser가 만든 문서에서는 스크립트가 돌지 않고 그림도 받지 않는다.
 * 읽은 노드를 화면에 옮기지 않고, 거르기를 지난 값으로 새 노드를 만든다. template에 담으면 `tr`처럼
 * 홀로 쓸 수 없는 태그도 읽힌다.
 */
export function parseMarkup(html: string): readonly (ParsedElement | string)[] {
  const parsed = new DOMParser().parseFromString(`<template>${html}</template>`, 'text/html');
  const template = parsed.querySelector('template');
  return template === null ? [] : childrenOf(template.content);
}

function childrenOf(parent: ParentNode & Node): readonly (ParsedElement | string)[] {
  return [...parent.childNodes].flatMap((child): readonly (ParsedElement | string)[] => {
    if (child.nodeType === Node.TEXT_NODE) return [child.textContent ?? ''];
    if (child.nodeType !== Node.ELEMENT_NODE) return [];
    const element = child as Element;
    return [
      {
        tag: element.localName,
        svg: element.namespaceURI === SVG,
        attributes: [...element.attributes].map(({ name, value }) => [name, value] as const),
        children: childrenOf(element),
      },
    ];
  });
}
