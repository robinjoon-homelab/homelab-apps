# 아키텍처 예제

할 일, 주문·판매, 재고를 한 Spring Boot 앱에서 실행한다. 로컬 학습과 CI 검증 전용이다. 운영 앱의 배포 목록에 넣거나 운영 코드·설정·DB를 가져오지 않는다.

## 실행

JDK 25를 선택하고 저장소 루트에서 실행한다.

```sh
./gradlew :samples:architecture:bootRun
```

[할 일 화면](http://127.0.0.1:9090/admin/todos)에서 제목을 입력하고 완료 처리한다. [REST Docs](http://127.0.0.1:9090/docs/index.html)에서 판매품목 등록, 주문 접수, 재고 등록 요청을 확인한다. 같은 SKU를 써도 주문 접수는 재고를 줄이지 않는다.

- 로그인 없이 로컬에서 사용한다. `127.0.0.1:9090`을 외부에 노출하거나 프록시로 전달하지 않는다. 이 포트를 먼저 비운다.
- 화면 폼은 세션의 CSRF 토큰을 사용한다. 브라우저 API 쓰기에도 할 일 화면의 `_csrf_header`와 `_csrf` 메타 값으로 헤더를 구성한다.
- [시작 클래스](src/main/kotlin/homelab/samples/architecture/ArchitectureApplication.kt)가 [전용 설정](src/main/resources/architecture.yaml)만 읽는다. Spring 설정에 환경 변수, JVM 시스템 속성, 실행 인자, 외부 설정 파일을 반영하지 않는다. **종료하면 메모리 H2의 모든 데이터가 사라진다.** 실제 사용자 데이터나 비밀을 입력하지 않는다.

JAR로 실행할 때는 먼저 빌드하고 모듈 디렉터리에서 시작한다. `bootRun`과 같은 포트를 사용한다.

```sh
./gradlew :samples:architecture:build
(cd samples/architecture && java -jar build/libs/application.jar)
```

### 빈 H2에서 첫 주문 접수

REST Docs의 판매품목 등록 예시는 `BOOK-001`을 사용한다. 주문 예시에 필요한 `MS-001`과 `KB-001` 중 하나라도 판매 중이 아니면 주문이 `409 Conflict`로 거절된다.

서버를 실행한 채 다른 터미널에서 두 SKU를 차례로 등록한다. 두 응답이 모두 `201 Created`인지 확인한다.

```sh
curl 'http://127.0.0.1:9090/api/offers' -i -X POST \
    -H 'Content-Type: application/json' -d '{"sku":"MS-001"}'
curl 'http://127.0.0.1:9090/api/offers' -i -X POST \
    -H 'Content-Type: application/json' -d '{"sku":"KB-001"}'
```

이어서 `MS-001` 1개와 `KB-001` 3개를 주문한다. 접수되면 `201 Created`와 주문 조회 경로가 담긴 `Location` 헤더를 받는다.

```sh
curl 'http://127.0.0.1:9090/api/orders' -i -X POST \
    -H 'Content-Type: application/json' \
    -d '{"lines":[{"sku":"MS-001","quantity":1},{"sku":"KB-001","quantity":3}]}'
```

## 검증

- [공통 설계 기준](../../docs/architecture.md)과 [테스트 기준](../../docs/testing.md)을 적용한다. [업무 영역과 루트 목록](src/test/kotlin/homelab/samples/architecture/architecture/HexagonalArchitectureTest.kt)은 3개 BC, 4개 루트다.
- `:samples:architecture:build`에서 구조·품질 규칙과 동작 테스트, REST Docs, UI 검사를 실행한다. 출력은 이 모듈의 `build/generated-snippets`, `build/docs/asciidoc/index.html`, `build/rendered-ui`에서 확인한다. [문서 원본](src/docs/asciidoc/index.adoc)에는 예제 스니펫만 연결한다.
- [Flyway V1~V4](src/main/resources/db/migration)는 기존 주문의 V3에서 V4로의 변환을 재현하는 고정 사본이다. 기존 주문의 SKU와 수량을 보존하고 판매품목을 자동 생성하지 않는다. 별도 DB에서 실행하며 운영 마이그레이션을 동기화하지 않는다.
- `./gradlew :samples:architecture:test --tests '*OrderLinesMigrationTest' --tests '*SampleStartupTest'`로 변환과 기동 격리를 확인한다. 전체 빌드에서 나머지 예제와 렌더링 결과도 확인한다.

## 예제의 업무 규칙

작은 상점의 판매 담당은 판매 가능 품목과 주문·취소를, 창고 담당은 실물 등록·입고·보유량을 결정한다. 선주문을 허용하며 품절 대응과 이행은 예제 범위 밖이다. 두 담당자가 SKU를 따로 등록하므로 한쪽에만 있는 SKU도 허용한다.

| BC | 루트와 상태 | 제약과 상태 전이 |
| --- | --- | --- |
| [todo](src/main/kotlin/homelab/samples/architecture/todo) | `Todo`의 ID, 제목, 완료 여부, 생성 시각 | 제목 1~200자, 공백만 입력 불가. 반복 완료는 같은 상태를 유지한다. |
| [ordering](src/main/kotlin/homelab/samples/architecture/ordering) | `Offer`의 UUID, 유일한 판매 SKU, 판매 상태 | 판매 중인 `ON_SALE`에서 `DISCONTINUED`로만 바뀐다. 반복 중단을 허용한다. |
| ordering | `Order`의 ID, 품목, 상태, 접수 시각 | 서로 다른 SKU 1~10개, 품목별 수량 1~100. `PLACED`에서 `CANCELLED`로만 바뀐다. 반복 취소를 허용한다. |
| [inventory](src/main/kotlin/homelab/samples/architecture/inventory) | `StockItem`의 유일한 창고 SKU, 실물 보유량 | 보유량은 0 이상, 입고량은 양수다. |

할 일은 상점과 독립적인 단일 루트 사례다. 판매 가능 여부와 실물 보유량은 판정 책임이 달라 두 BC가 SKU를 각각 해석한다. 주문은 재고를 조회하거나 예약하지 않는다. 두 영역 사이에 이벤트 전송이나 자동 동기화도 없다.

판매품목은 주문 없이 등록·중단할 수 있다. 주문은 구매 요청으로 만들고 판매 중단 이후에도 조회·취소할 수 있다. 생명주기가 달라 같은 `ordering`에 두 루트를 둔다.

`OrderLine`은 주문이 소유하는 불변 값이다. 접수 후 품목을 바꾸지 않으며 판매품목 객체 대신 SKU를 보관한다. `OrderRepository`가 헤더와 품목을 한 거래에서 두 테이블에 저장하고 함께 복원한다.

새 주문은 조회 시점에 모든 SKU가 판매 중이어야 한다. **조회 직후 판매 중단이 커밋돼도 읽어 둔 상태로 주문을 접수할 수 있다.** 판매품목을 잠그지 않고 주문만 쓴다. 취소·판매 중단·재고 변경은 각 서비스의 쓰기 트랜잭션에서 대상 행을 잠그고 저장한다.

## 분류 사례

아래는 요구가 바뀔 때 [경계 선정 절차](../../docs/architecture.md#새-기능을-분류하는-절차)를 적용하는 사례다.

- 접수 후 수량 변경을 허용한다면 `Order`에서 중복·수량·취소 상태를 검사하고 잠금 아래 품목 값을 교체한다. 개별 식별이 필요한 품목도 주문 안에서만 관리한다면 자식 엔티티로 둔다.
- 판매 상담원이 독립된 반품 접수와 심사를 담당하면 `ordering`의 새 루트를 검토한다. 주문 ID로 참조하고 반품 총량 제한을 추가할 때는 원자성을 재검토한다.
- 공급자 발주와 납기를 구매 담당자가 독립적으로 관리하고 창고는 수동 입고한다면 구매 BC를 검토한다. 상품 설명 추가만 필요하면 먼저 판매품목의 속성으로 충분한지 확인한다.
- 판매 중인 SKU별 주문량은 주문의 조회 모델로 제공한다. 실물 보유량까지 합치려면 [BC 간 연동 계약](../../docs/architecture.md#bc-간-연동)을 먼저 정한다.
