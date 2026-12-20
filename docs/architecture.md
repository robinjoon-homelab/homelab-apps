# 서버 아키텍처와 업무 경계

세 운영 서버는 독립적으로 빌드·실행·배포한다. 업무 코드·HTTP·스키마·Flyway 이력·테스트 데이터는 각 앱이 소유한다. 다른 앱의 코드·산출물에 의존하거나 스키마를 직접 읽고 쓰지 않는다. CLI도 서버 구현에 의존하지 않는다.

앱별 선택 근거와 실패·일관성 계약은 [블로그](../apps/notion-blog/docs/ddd-architecture.md), [수집 플랫폼](../apps/scraping-platform/docs/ddd-architecture.md), [Agent Docs](../apps/agent-docs/docs/ddd-architecture.md)에서 확인한다. 공통 검사기가 허용하는 범위로 앱의 규칙을 넓히지 않는다.

## 빌드와 실행 경계

- [운영 앱 등록부](../delivery/apps.json)는 서버와 선택한 CLI를 등록한다. [Gradle 설정](../settings.gradle.kts)은 [모듈 역할](../build-logic/src/main/kotlin/homelab/ModuleRegistry.kt)에 따라 공통 모듈과 예제를 별도로 등록한다. 운영 앱과 예제 모두 `homelab.spring-app`으로 구조 검사를 적용한다. `architecture-tests`를 선택 기능에 넣지 않는다.
- [아키텍처 예제](../samples/architecture/README.md)는 `Role.SAMPLE`로 `thymeleaf-kit`과 `h2-test-support`를 선택한다. 운영 앱과 예제 사이에 양방향으로 소스·리소스·테스트·산출물 의존을 두지 않는다. [예제의 고정 SQL 사본](../samples/architecture/README.md#검증)은 전용 H2에만 적용한다. 정상 업무 예제와 [검사기 반례](quality-maintenance.md#fixture-규약)를 구분한다.
- 공통 모듈에서 앱이나 예제를 참조하지 않는다. 테스트 지원은 테스트 구성에, 품질 규칙은 분석 도구 구성에만 둔다. 다른 프로젝트의 출력 폴더나 로컬 JAR로 우회하지 않는다. 단독 빌드에서 다른 앱과 예제의 컴파일·테스트·패키징이 실행되지 않는지 확인한다.
- 운영 라이브러리에서 별도 테스트 계약을 배포할 때는 `*TestContracts` 구성과 `Homelab-Test-Contracts` JAR 매니페스트 표식을 함께 쓴다. [로그인 계약](../platform/admin-login/build.gradle.kts)처럼 소비 앱의 테스트에만 연결하고, 운영 구성에서 직접·간접으로 선택되거나 실행 JAR에 포함되면 실패해야 한다.
- 직접 선택한 버전은 [카탈로그](../gradle/libs.versions.toml)에서 관리한다. [서버 플랫폼](../platform/server-versions/build.gradle.kts)은 Boot BOM과 공통 버전 제약을 제공한다. 라이브러리 포함 여부는 서버 관례와 앱별 기능으로 결정한다. CLI는 자체 의존성만 선택한다.
- 버전을 바꾸면 모듈별 `compileClasspath`·`runtimeClasspath`·`testCompileClasspath`·`testRuntimeClasspath`와 실행 JAR 또는 설치본을 비교한다. 요청과 선택 버전 차이는 `dependencyInsight`로 확인한다. 런타임과 테스트 런타임 잠금 파일은 Gradle로 갱신하고 직접 편집하지 않는다.

## 새 기능을 분류하는 절차

**바운디드 컨텍스트(BC)**는 용어와 모델이 같은 뜻으로 통하는 업무 범위다. 업무 목적과 규칙을 누가 결정하고 왜 바꾸는지로 구분한다. **어그리게이트**는 한 루트가 소유한 상태의 일관성을 지키는 단위다. 한 BC에 여러 루트가 있을 수 있다. [Evans의 DDD Reference](https://www.domainlanguage.com/wp-content/uploads/2016/05/DDD_Reference_2015-03.pdf) · [Fowler의 Bounded Context](https://martinfowler.com/bliki/BoundedContext.html)

1. 명령과 조회를 구분해 주체·성공·실패·동시 요청 때 허용하는 결과를 정한다. 결과를 바꾸는 업무 사실이 빠졌을 때만 질문하고 확정된 부분은 진행한다.
2. 의미와 결정 책임이 같으면 기존 BC에 둔다. 독립적인 목적·모델이 필요할 때만 새 BC를 만든다. 용어 충돌은 단서다. 팀·소비자·클래스·테이블·API·화면 수나 향후 확장 가능성만으로 분리하거나 합치지 않는다. 업무 모델이 없는 기술 연결은 `config`·어댑터에 둔다.
3. 이미 있는 사실을 모아 읽으면 조회 모델이나 조회용 `Store`를 쓴다. 여러 루트를 읽어도 새 루트가 필요한 것은 아니다. 없는 사실을 조회하려면 그 사실을 기록할 소유자도 정한다.
4. 루트와 생명주기나 불변식을 공유하면 필드·값·자식 엔티티로 둔다. 독립적으로 생성·변경·종료되고 자기 규칙이 있으면 같은 BC에 새 루트를 검토한다. 자식 ID만으로 나누지 않는다. 큰 컬렉션·무제한 이력·잠금 경합은 소유와 보존 조건부터 검토한다. 소유가 불명확하면 루트·테이블을 확정하거나 공용 도메인에 임시 배치하지 않는다.
5. 읽기·쓰기 대상, 판정 시점과 실패 계약을 정한다. 여러 루트를 원자적으로 써야 한다면 경계와 불변식을 재검토하고 이유·잠금 순서·롤백 범위를 기록한다. 트랜잭션 하나가 필요하다는 이유로 BC나 루트를 합치지 않는다.
6. 도메인과 포트, 유스케이스, 어댑터, 조립을 변경한다. 같은 변경에서 앱의 BC·루트 등록과 문서, [행동 테스트](testing.md)를 갱신한다.

### 변경 설명에 남길 최소 기록

소유 루트와 선택 근거, 불변식, 실패·동시 실행 계약을 남긴다. 새 BC·루트나 생명주기·일관성·연동 계약 변경에는 확정한 업무 사실과 남은 질문, 소유 BC와 상태, 읽기·쓰기 대상과 판정 시점, 이전 선택을 바꾼 이유와 채택하지 않은 대안, 바뀐 패키지·등록 목록·테스트를 함께 기록한다.

## BC 간 연동

- 각 BC가 자기 저장소·테이블과 변경 트랜잭션을 소유한다. 코어와 어댑터 모두 다른 BC의 모델·포트·구현을 직접 참조하지 않는다. `config`만 빈 조립에 필요한 타입을 참조한다. 공용 포트나 함수 값으로 업무 호출을 감추지 않는다.
- 소비 측 코어는 자기 모델과 포트를 사용한다. 입력 어댑터는 인증 결과처럼 앱 안에서 공유할 사실만 루트 `application/model`의 불변 계약으로 받아 자기 모델로 번역한다. 공용 계약·어댑터는 특정 BC 타입을 참조하거나 권한 등 업무 판단을 맡지 않는다. 같은 값이라도 의미·제약이 달라지면 별도로 모델링한다.
- 공개 데이터·번역 책임·판정 시점·실패·재시도·원자성을 정한 뒤 전달 방식을 정한다. 연동만을 이유로 비동기 전달을 추가하지 않는다. 여러 BC가 동시에 커밋해야 한다면 분리 전제를 재검토한다. 실패를 무시하는 연속 호출로 처리하지 않는다.
- 결과와 변경 이유가 모두 같을 때만 앱 간 코드를 공유한다. 로그인 잠금처럼 변하는 상태와 `Clock`, 보안 체인·공개 경로·헤더·리다이렉트는 소비 앱마다 조립한다. 공통 모듈은 앱을 참조하지 않는다.

## 패키지 배치

업무 패키지 하나가 BC 하나다. `blog.posts.domain` 같은 중첩 기능 경로는 금지하며 계층 아래에는 역할·구현 하위 패키지를 둘 수 있다.

```text
<bc>/domain/                         BC 안에서 의미·제약이 같은 공유 값·예외
<bc>/domain/<aggregate>/             루트 하나와 소유 ID·값·엔티티
<bc>/domain/<aggregate>/<helper>/    같은 어그리게이트 내부
<bc>/application/model/              순수 유스케이스 데이터
<bc>/application/port/input/         유스케이스 계약
<bc>/application/port/output/        저장소·외부 기능 계약
<bc>/application/service/            유스케이스 구현
<bc>/adapter/inbound/<group>/        입력 변환, HTTP는 web
<bc>/adapter/outbound/<group>/       외부 구현, Exposed는 persistence
application/model/                   앱 안에서 공유하는 불변 데이터 계약
domain/AggregateRoot.kt              공용 기술 표식
config/                              빈 조립·기술 설정
```

- 모든 운영 클래스는 허용 계층 또는 시작 클래스에 둔다. 검사 밖에 새 클래스를 두어 회피하지 않는다.
- 앱 루트의 `domain`에는 `AggregateRoot`만 둔다. 루트 직속 `application`·`adapter`는 [공용 계약](#bc-간-연동)에 따라 배치한다.

## 의존 규칙

`adapter → application → domain` 방향을 지키고 패키지 순환을 금지한다. 아래의 ‘자기 BC’에는 허용된 루트 공용 타입도 포함한다.

- `domain`은 언어 타입과 자기 BC 도메인만 사용한다.
- `application/model`은 언어 타입·자기 BC 도메인·모델만 사용한다. 포트는 모델을 참조할 수 있고 모델은 포트를 참조하지 않는다.
- 입력·출력 포트는 언어 타입·자기 BC 도메인·모델·포트만 사용한다. Spring·Exposed·HTTP·서비스 구현·어댑터·설정을 참조하지 않는다.
- `application/service`는 자기 BC의 도메인·애플리케이션을 사용한다. Spring 타입은 **`org.springframework.transaction.annotation`의 `Transactional`·`Propagation`·`Isolation`만** 허용한다.
- 입력 어댑터는 자기 BC 입력 포트·도메인·모델과 입력 기술을, 출력 어댑터는 자기 BC 출력 포트·도메인·모델과 외부 기술을 사용한다. 서비스 구현·반대 방향 포트·다른 어댑터 그룹·`config`를 직접 참조하지 않는다.
- Exposed·Spring JDBC·`java.sql`·`javax.sql`은 출력 어댑터의 `persistence` 경로와 `config`에서만 사용한다. Exposed 행·테이블·쿼리·트랜잭션 타입을 포트·도메인·웹 요청/응답으로 노출하지 않고 어댑터 안에서 변환한다.
- `config`는 모든 BC 구현의 조립과 기술 설정에 접근할 수 있지만 금지된 업무 호출을 만들지 않는다.

코어의 직접 I/O는 금지한다. 대상은 `java.io`, `java.sql`, `javax.sql`, `java.net`, `java.nio.file`, `java.nio.channels`, `java.rmi`, `java.util.prefs`, `kotlin.io`와 `Process`·`ProcessBuilder`·`ProcessHandle`·`Runtime`이다. 예외는 순수 계약 `java.io.Serializable`과 주소 값 `java.net.URI`뿐이다. 파일·네트워크·DB·외부 프로세스는 출력 포트로 요청한다.

### 공통 AI 클라이언트

- 앱의 `config`에서 `homelab.ai.AiClient.gateway(apiKey)`를 빈으로 조립한다. 실제 요청과 응답 변환은 해당 BC의 출력 어댑터에서만 수행한다. [모듈 선택과 사용법](verification.md#ai-클라이언트)을 따른다.
- `homelab.ai`의 공개 클라이언트·요청·응답·옵션·예외 타입을 출력 어댑터와 `config` 밖에서 참조하지 않는다. 포트에는 업무 모델만 노출한다. 도메인·서비스·입력 어댑터는 벤더와 API 형식을 알 필요가 없다.
- 앱에서 `homelab.ai.internal`, Spring AI, OpenAI SDK로 직접 우회하지 않는다. 기존 MCP 서버 조립에 쓰는 `WebMvcStatelessServerTransport`와 그 `Builder`만 `config`에서 예외로 허용한다.
- `:platform:ai-client`는 다른 앱·CLI·예제·업무 라이브러리의 코드와 테스트를 참조하지 않는다. 프로젝트 의존은 버전 플랫폼과 품질 검사 도구만 허용한다. 앱별 모델 선택과 프롬프트는 공통 모듈에 넣지 않는다.

### 역할과 위치

- 컨트롤러와 합성 컨트롤러 애너테이션은 입력 어댑터의 `*Controller`, `@Configuration`은 `config`의 `*Config`에 둔다. 시작 클래스의 `@SpringBootApplication`은 예외다.
- 입력 포트 구현은 자기 BC 서비스, 출력 포트·`*Repository` 구현은 자기 BC 출력 어댑터에 둔다. 보조 서비스에 포트 구현을 강제하지 않는다.
- 포트 역할의 전체 경로는 구현 경로에 **연속된 완전한 세그먼트**로 들어가야 한다. `port/output/payment/refund`는 `adapter/outbound/stripe/payment/refund` 또는 `adapter/outbound/payment/refund/stripe`에서 구현한다. 하위 역할이 없는 포트는 자기 기능의 해당 구현 계층에 둔다. 루트 공용 포트는 기능별 구현에서 사용할 수 있다. 입력 어댑터가 호출하는 입력 포트에도 역할 경로를 맞춘다.
- 어댑터 격리 단위는 **BC + 방향 + 첫 그룹**이다. `outbound/stripe/...`와 `outbound/paypal/...`은 격리되고 같은 그룹의 하위 패키지는 함께 쓸 수 있다. 공급자 격리는 첫 그룹으로 표현한다.
- 포트 패키지의 `UseCase`·`Repository`·`Port`·`Source`·`Catalog`·`Reporter`·`Gateway`·`Verifier`·`Store`·`Lookup`·`Classifier` 접미사는 인터페이스에 쓴다. `Command`·`Result`와 입력 포트의 예외 타입은 순수 데이터 계약으로 둘 수 있다.

### 어그리게이트 규칙

- 루트에 `@AggregateRoot`를 붙이고 `<bc>.domain.<aggregate>` 바로 아래에 하나만 둔다. BC의 `domain` 바로 아래나 루트의 하위 패키지에 새 루트를 두지 않는다.
- 생성자·생성된 `copy`는 비공개, 프로퍼티는 `val`로 유지하고 생성·복원·상태 전이를 구분한다. 생성·복원·복사 어느 경로로도 불변식을 우회하지 못하게 한다. 외부에서 받은 중첩 컬렉션과 요소의 [소유권](code-quality.md#상태와-금지-문법)을 확인한다.
- 도메인은 다른 어그리게이트의 루트 객체 대신 의미가 맞는 ID·불변 값을 참조한다. 자기 루트는 내부 하위 패키지에서 참조할 수 있다. 자기 BC 애플리케이션·어댑터와 `config`는 루트를 사용하고 서비스는 여러 저장소를 호출할 수 있다.
- 루트를 다루는 출력 포트는 이름과 무관하게 저장소다. **포트 하나의 루트는 최대 하나, 루트 하나의 출력 포트도 최대 하나**이며 상속·제네릭에도 적용한다. 루트를 노출하지 않는 조회용 `Store`는 별도 계약이다.

## 의존성 주입과 빈 조립

- 운영 의존성은 생성자 `private val`로 받는다. 필드·세터·메서드의 `@Autowired`·`@Inject`·`@Resource`·`@Value` 주입은 금지한다.
- 유스케이스에 `@Service`·`@Component`를 붙이지 않고 `config`의 `@Bean`으로 조립한다.
- 테스트 프레임워크 주입은 [테스트 예외](code-quality.md#테스트-코드의-차이)를 따른다.

## 트랜잭션

- DB 업무 단위는 유스케이스의 Spring `@Transactional`로 정한다. 행 잠금과 관련 조회·저장은 쓰기 트랜잭션 안에서 수행한다. 기본 `REQUIRED`의 참여 범위와 프록시를 거친 호출인지 확인한다. 직접 생성한 객체나 자기 호출은 새 트랜잭션 경계가 아니다. `readOnly`를 접근 제어나 쓰기 차단에 쓰지 않는다.
- Exposed Spring Boot 4 스타터의 `springTransactionManager`를 사용한다. `Database`·매니저를 중복 구성하거나 저장소에서 `transaction {}`을 열지 않는다. 유스케이스에 `TransactionTemplate`·매니저를 주입하거나 공통 트랜잭션 추상화·데코레이터를 추가하지 않는다.
- 모든 입력·출력 어댑터의 클래스와 메서드에서 직접·합성·상속 `@Transactional`, 트랜잭션 인프라 의존과 수동 제어를 금지한다. 연결·커넥터 경유와 메서드 참조도 포함한다. 일반 저장소 조회는 허용한다. [검사 대상과 JTA 도입 조건](quality-maintenance.md#트랜잭션-검사-확장)
- 기본 롤백 대상은 `RuntimeException`과 `Error`다. 다른 예외도 롤백해야 하면 `rollbackFor`를 명시한다. 가상 스레드에서도 JDBC 트랜잭션 안의 작업을 비동기 실행이나 다른 코루틴 디스패처로 넘기지 않는다. 트래픽과 쿼리에 맞게 연결 풀을 제한한다.

## 자동 검사와 완료 조건

- Gradle 프로젝트는 빌드 단위다. 서버 내부 BC·루트 목록은 앱별로 한 번 등록한다. 시작 클래스와 루트 기술 패키지를 구분한 뒤 운영 클래스와 양방향으로 대조한다. 빈 스캔, 미등록 BC·루트, 코드가 없는 등록, 예상 밖의 최상위 패키지, 테스트 클래스 혼입을 허용하지 않는다.
- ArchUnit 공통·DDD·BC 규칙을 모두 적용한다. 코어 순수성, 포트 방향과 역할, 어댑터 그룹, BC 직접 참조, 루트·저장소, 트랜잭션 소유권을 확인한다. 모듈 최상위 타입에도 [BC 간 연동](#bc-간-연동) 규칙을 적용한다.
- 세 서버와 예제는 [같은 BC 등록 목록](../platform/architecture-tests/src/main/kotlin/homelab/architecture/ProductionArchitectureTest.kt)으로 Spring Modulith의 [`ApplicationModules.verify()`](../platform/architecture-tests/src/main/kotlin/homelab/architecture/BusinessModules.kt)를 실행한다. 각 모듈의 운영 클래스만 대상으로 BC 이름·패키지를 먼저 대조하고 순환과 비공개 타입 참조를 검사한다. 모듈 전체 개방이나 위반 무시 목록을 쓰지 않는다. Modulith는 테스트에만 둔다.
- [검사기 유지보수](quality-maintenance.md)에 따라 정상·위반 사례를 확인한다. 누락된 루트 표식, 함수 값·반사·인라인·값 클래스 소거를 통한 결합, 조립 내용과 실제 쓰기 대상은 코드 검토로 확인한다. 불변식과 실패 경로는 [테스트](testing.md)로 확인하고 해당 빌드를 통과한다.
