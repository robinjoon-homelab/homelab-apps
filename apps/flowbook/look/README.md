# 부품 모양의 허용 목록

에이전트가 쓴 부품의 HTML과 CSS에서 무엇을 받을지 [allowed.json](allowed.json) 하나로 정한다. 서버는 저장할 때 검사해서 거절하고, 웹은 그릴 때 다시 걸러낸다. 두 쪽이 이 파일을 직접 읽으므로 사본을 만들지 않는다.

목록에 없는 것은 모두 받지 않는다. 이름의 대소문자는 구별하지 않는다. 다만 `viewBox` 같은 SVG 속성은 적힌 그대로 비교한다.

## HTML과 SVG

바깥 요소는 하나다. 글자와 속성 값의 `{{입력값 이름}}`은 부품에 있는 입력값만 가리킬 수 있다.

| 키 | 뜻 |
| --- | --- |
| `maxBytes` | 부품 하나의 UTF-8 크기 한도 |
| `tags.html`, `tags.svg` | 태그. `svg` 안의 요소에는 SVG 목록만 적용한다. |
| `attributes.common`, `commonPrefixes` | 모든 태그에 쓰는 속성과 접두사 |
| `attributes.html`, `attributes.svg` | HTML 태그와 SVG 태그에만 쓰는 속성 |
| `attributes.boolean` | 있기만 하면 켜지는 속성. 아래 `입력값이 들어가는 자리`를 따른다. |
| `attributes.svgColor` | 값에 아래 `color` 규칙을 적용하고 `none`을 더 받는 SVG 속성 |
| `attributes.byTag` | 그 태그에만 쓰는 속성. `img`의 `src`는 `{{이미지 입력값}}` 하나일 때만 받는다. |
| `attributes.typeValues` | `type` 속성에 쓸 수 있는 값 |
| `attributes.refusedOnHost`, `refusedOnHostPattern`, `refusedOnHostPrefixes` | 선택지와 참·거짓 입력값의 이름으로 쓸 수 없는 낱말, 정규식, 접두사 |

- 선택지와 참·거짓 입력값은 이름 그대로 호스트 요소의 속성이 된다. `onclick`이나 `style`이라는 이름을 받으면 선택지의 값이 코드나 스타일로 실행된다. 이 이름은 소문자로 시작하고 소문자, 숫자, `-`만 쓴다. `on`이나 `one-line`은 받는다.
- `svgColor`를 뺀 SVG 속성의 값은 `^[\w\s.,()+%-]*$`에 맞아야 한다.

### 입력값이 들어가는 자리

참·거짓 입력값이 꺼진 것과 값이 없는 것은 같다. 비운 글자도 없는 값이다.

- `attributes.boolean`의 속성에 `checked="{{on}}"`처럼 입력값을 넣으면 값이 있을 때만 속성을 붙인다. 입력값을 넣지 않은 `disabled`는 늘 붙인다.
- `data-when="이름"`은 값이 있을 때, `data-when="이름=값"`은 같을 때 그 요소를 남긴다.
- `data-when="이름=true"`는 켜졌을 때, `data-when="이름=false"`는 꺼졌거나 값이 없을 때 남긴다.

## CSS

`@`로 시작하는 규칙과 겹쳐 쓴 규칙은 받지 않는다. 선택자 하나가 틀리면 그 규칙 전체가 틀린 것이다. 닫지 않은 주석이 있으면 그 뒤를 모두 받지 않는다. 따옴표 안의 `/*`는 주석이 아니다.

| 키 | 뜻 |
| --- | --- |
| `selectors.pseudoClasses` | 괄호 없이 쓰는 의사 클래스 |
| `selectors.nthPseudoClasses` | 괄호에 `2n+1`, `odd` 같은 순서를 넣는 의사 클래스 |
| `selectors.selectorPseudoClasses` | 괄호에 단순 선택자를 넣는 의사 클래스. 결합자와 쉼표는 넣지 못한다. |
| `selectors.pseudoElements`, `slotted` | 선택자의 끝에만 오는 가상 요소. `slotted`는 적힌 모양 그대로만 받는다. |
| `selectors.attributeOperators`, `combinators` | 속성 비교 기호와 결합자 |
| `refusedOnBareHost` | 조건 없는 `:host`에 쓸 수 없는 속성과 값 |
| `functions`, `units` | 값에 쓸 수 있는 함수와 단위 |
| `tokenValues.functions` | 토큰의 값에 쓸 수 있는 함수 |

`properties`는 속성을 값의 종류로 묶는다.

| 묶음 | 받는 값 |
| --- | --- |
| `any` | 낱말, 숫자, `functions`에 있는 함수. 색과 따옴표로 감싼 글자는 받지 않는다. |
| `keyword` | 적힌 낱말 하나 |
| `font` | `var(--토큰)`이나 `inherit` 하나 |
| `color` | `var(--토큰)`과 `colorKeywords`. 공백으로 나눠 여러 개를 쓸 수 있다. |
| `line` | 단위가 있는 숫자와 `0`, `lineKeywords`, 색을 섞은 값 |
| `shadow` | `var(--토큰)`이나 `none` 하나 |
| `string` | 따옴표로 감싼 글자 |

- `var()`는 디자인 시스템에 있는 토큰만 부르고 대체값을 받지 않는다.
- 토큰은 종류가 맞는 자리에만 쓴다. `font`에는 글자, `color`와 `line` 묶음에는 색, `shadow` 묶음에는 그림자, `any` 묶음에는 간격과 모서리 토큰을 쓴다. 글자 토큰은 크기와 굵기까지 담은 값이라 `font` 말고 `font-size`, `font-weight`, `line-height` 같은 속성은 `inherit`만 받는다. 이 검사는 서버만 한다. 웹이 그대로 두어도 브라우저가 선언을 버린다.
- 모든 값에서 `#색`, 역슬래시, 중괄호, `<`, `!important`를 받지 않는다. 값에서 빠져나와 다른 규칙을 만드는 데 쓰인다.
- `vw`와 `vh`가 없는 이유는 시안을 브라우저 창이 아니라 화면 크기의 틀 안에 그리기 때문이다.
- 토큰의 이름에는 글자, 숫자, `_`, `-`만 쓴다. 값에는 `#색`을 쓸 수 있고 `var()`는 쓸 수 없다.

- `refusedOnBareHost`는 부품을 늘 숨기는 스타일을 막는다. 보이지 않는 부품으로 부품 수를 늘리면 예외 비율이 낮아 보인다. 선택자가 `:host`나 `:host(*)`이면 조건이 없는 것이고, 쉼표로 나눈 선택자 가운데 하나만 그래도 적용한다. 숫자는 값으로 견주어 `0`, `0.0`, `0%`를 모두 막는다. `:host([state="busy"])`처럼 조건이 있으면 받는다.

## 목록 바꾸기

서버의 검사와 웹의 [거르기](../frontend/src/domain/look)가 함께 바뀐다. 이미 발행한 디자인 시스템에서 쓰던 것을 빼면 그 부품은 웹에서 일부가 걸러진 채로 보인다. 외부 주소를 부르거나 스크립트를 실행하거나 틀 밖에 그릴 수 있는 것은 넣지 않는다.
