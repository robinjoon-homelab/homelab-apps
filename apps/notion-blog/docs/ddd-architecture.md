# 블로그 아키텍처와 도메인 경계

[공통 아키텍처](../../../docs/architecture.md)에 따라 업무 경계를 정한다. 이 문서는 블로그의 선택 근거와 일관성 계약을 다룬다. [테스트 범위](development.md#테스트-범위) · [실행과 검증](development.md#실행과-검증)

## 분류 사례

- **기존 루트:** 새 Notion 블록 종류 지원은 Post가 소유한 BlockTree의 콘텐츠 값과 스냅샷 형식을 바꾸는 일이다. 블록 저장소나 블록 루트를 만들지 않는다.
- **자식 값:** 공개 결정(`PostPublication`)과 소스 바인딩은 게시글마다 하나이므로 Post 어그리게이트의 값으로 둔다. 가져온 내용은 Post가 소유한 불변 `PostRevision`이다.
- **같은 BC의 새 루트:** 표현 프로필은 사이트 설정 없이 등록·버전 관리되고 여러 설정에서 선택될 수 있으므로 SiteConfiguration과 다른 루트이며 `PresentationProfileRef`로 참조한다.
- **같은 BC의 새 루트(시리즈):** 시리즈는 글 없이 만들고 지우며 소속 글의 순서가 시리즈의 불변식이다. 순서를 Post 필드로 두면 순서 변경이 여러 Post를 쓰고 발행 저장과 같은 행을 다투므로, Series가 순서 있는 `PostId` 목록을 소유한다. 글당 0..1 소속은 여러 Series에 걸친 규칙이라 DB 유일 제약으로 보장한다. 소속은 Post에 두지 않는다.
- **조회:** RSS 피드는 저장된 공개 결정·공개본 revision·최초 게시 시각을 읽는 조회 모델이다. 피드용 루트나 저장 테이블을 만들지 않는다.
- **판단 보류:** 백링크·관련 글은 본문 링크를 영속 관계로 저장해야 하는 요구가 확인될 때 별도 조회 모델을 검토한다. 링크를 Post 간 관계로 저장하지 않는다.

## 현재 업무 규칙

**공개 여부는 이 앱의 관리자 명령과 DB 상태만 결정한다.** Notion의 `public_url`·휴지통·이동·접근 오류는 진단 정보일 뿐 공개 여부를 바꾸지 않는다. 글은 Notion에서만 만들고 고친다. 앱은 Notion 글 데이터베이스의 글을 찾아 revision으로 가져오고, 관리자가 미리보기를 확인한 뒤 발행한다. 공개 읽기는 저장된 공개본 revision만 제공하며 Notion을 호출하지 않는다. Notion·파일 서버 호출은 관리자의 새로고침·마이그레이션과 스케줄러가 DB 트랜잭션 밖에서 한다.

| BC | 루트와 소유 상태 | 규칙 |
| --- | --- | --- |
| `blog` | Post: `PostId`, 소스 바인딩, `PostPublication`(공개 여부·공개본 revision·보관 여부·generation), 최신 revision 포인터, 최초 게시 시각, 원래 작성 시각(`authoredAt`), 이전 소스 매핑, 카테고리 ID 집합. revision(`PostRevision`: 제목·요약·태그·표지·`BlockTree`·소스 revision)은 불변이며 수정·삭제하지 않는다. | 공개 여부는 발행·발행 취소·보관·복원 명령과 1회성 레거시 이전만 바꾼다. 동기화·카탈로그 스캔·마이그레이션은 공개 상태를 쓰지 않는다. 발행·취소·보관·복원은 generation을 올린다. 보관하면 비공개이며 동기화·발행 대상이 아니고, 복원해도 비공개다. 최초 게시 시각은 한 번 정하면 바꾸지 않는다. 작성 시각과 이전 소스 매핑은 신규 이전 글에만 등록하며 이후 바꾸지 않는다. 카테고리는 관리자만 바꾸며 revision·공개 상태·generation과 독립적이다. |
| `blog` | BlogPublication: 레거시 공개 범위(루트 `PostId`·활성 revision) | 이전 데이터로 보존한다. 새 공개 판정에 쓰지 않는다. 새로 만드는 경우는 사이트 설정의 첫 적용뿐이며 `site_configuration.publication_id`가 참조할 빈 행(루트·활성 revision 없음)이다. |
| `blog` | SiteConfiguration: 단일 사이트의 `SiteDocuments`(루트는 선택, 헤더·푸터), 메타데이터, 표현 프로필 참조 | 설정 동기화에 실패하면 마지막 정상 설정을 유지한다. |
| `blog` | PresentationProfile: `PresentationProfileRef`(ID·버전), 키, 토큰, 신뢰된 자산 | 저장한 버전은 바꾸지 않는다. 키마다 명시적으로 활성화한 현재 버전만 선택한다. |
| `blog` | SyncState: `SyncTarget`별 다음 갱신 시각, 마지막 성공 시각, 연속 실패 기록(`MEDIA` 포함) | 실패 횟수와 마지막 실패 종류는 함께 존재한다. 성공하면 실패 기록을 지우고 실패하면 백오프한다. |
| `blog` | HomeConfiguration: 단일 홈의 목록 형태·정렬·쪽 크기·표시 항목 | 관리자만 저장한다. 설정이 없으면 목록형·최신순·10개·모든 항목 표시를 사용한다. Notion 설정 동기화는 읽거나 쓰지 않는다. |
| `blog` | Category: ID·이름·표시 순서 | 화면에서는 "태그"라고 부른다. 앱에서 생성·수정·삭제한다. 이름은 공백 제거 후 1~50자이며 대소문자 구분 없이 유일하다. 글에 배정된 카테고리는 삭제하지 않는다. |
| `blog` | Series: `SeriesId`·제목·설명·순서 있는 소속 `PostId` 목록 | 관리자만 생성·수정·삭제한다. 제목은 공백 제거 후 1~100자, 설명은 0~300자이며 소속 글은 중복되지 않는다. 글은 시리즈 0개 또는 1개에 속한다. 시리즈 삭제·제외·이동은 글·태그·revision·공개 상태·generation을 바꾸지 않는다. 새 시리즈는 비어 있고 기존 글을 자동으로 묶지 않는다. |

**하나의 BC:** 게시글·분류·홈 표현은 같은 블로그의 공개 대상을 다루며, 사이트 설정·표현 프로필·동기화도 이 공개 규칙을 따른다. Notion에서 가져온 내용과 앱이 관리하는 공개·분류·표현을 하나의 `blog` BC로 유지한다. 테이블·서비스·어댑터 수는 분리 근거가 아니다.

**여러 루트:** Post는 문서마다 revision이 쌓이고 관리자 명령으로 공개가 바뀌며, SiteConfiguration은 설정 동기화로, PresentationProfile은 배포 산출물로, SyncState는 대상별 일정으로 바뀐다. 생명주기와 동시 변경이 다르므로 별도 루트로 둔다. `SyncTarget`·`PostId`·`PresentationProfileRef`로 서로 참조한다.

HomeConfiguration은 Notion 설정 동기화 전에도 편집할 수 있고, Category와 Series는 글에 배정되기 전에 생성·수정할 수 있어 각각 독립 루트다. 홈 설정을 SiteConfiguration에 합치면 Notion이 전체 설정을 다시 저장할 때 관리자 선택을 덮어쓰므로 별도로 저장한다. 카테고리 배정은 Post의 자식 상태이며 별도 루트를 만들지 않는다.

### 홈과 카테고리

**용어:** 화면의 "태그"는 코드·DB의 `Category`(`category`·`post_category`)이며 ID·이름·표시 순서·다중 연결을 그대로 쓴다. 화면의 "Notion 원문 태그"는 revision의 `PostProperties.tags`다. 화면의 "태그 표시"는 `HomePostDetails.showCategories`다. 코드의 `tags`가 이미 원문 태그를 뜻하므로 `Category`를 `Tag`로 바꾸지 않는다.

- 홈은 목록형·썸네일 목록형·카드형 중 하나로 표시한다. 원래 작성 시각, 없으면 최초 게시 시각의 최신순·오래된 순을 선택하며 동률은 글 ID 순서다. 쪽 크기는 1~50개다. 요약·날짜·카테고리는 각각 표시 여부를 저장한다. 홈 설정은 마지막 저장이 우선한다.
- 글자 목록은 표지를 숨긴다. 썸네일 목록과 카드에는 해당 항목의 공개본 revision에 보관한 표지만 쓴다. 표지가 없으면 글자만 표시하며 다른 글의 표지나 기본 이미지로 대체하지 않는다.
- 검색어와 선택한 태그가 없는 썸네일 목록 첫 쪽에서 최신순의 첫 글에 보관한 표지가 있으면 그 글을 넓게 표시한다. 정렬 순서와 무관하게 이 첫 쪽의 첫 글에 표지가 없고 사용자 지정 머리글도 없으면 [한강 삽화](../src/main/resources/static/app/han-river.webp)를 사이트 장식으로 한 번만 표시한다. 빈 목록에는 삽화를 넣지 않는다.
- 홈은 저장된 설정을 사용한다. 관리자 화면의 저장 전 표시 예시는 공개 홈을 바꾸지 않는다. 기존 루트 문서의 내용·주소·공개 상태는 유지하되 임의의 ‘소개 문서’ 링크를 만들지 않는다.
- 글에는 카테고리를 여러 개 배정할 수 있고 빈 선택은 배정을 해제한다. 배정 변경은 즉시 목록에 반영하며 본문·Notion 태그·revision·발행 상태·generation을 바꾸지 않는다. 새 글은 미분류이고 기존 글을 자동 분류하지 않는다.
- 카테고리 이름은 대소문자 구분 없이 중복을 막고 표시 순서는 0 이상의 정수다. 같은 순서는 이름·ID로 정렬한다. 초안·보관 글을 포함해 배정된 글이 하나라도 있으면 삭제를 거절한다.
- 공개 카테고리 탐색과 개수에는 공개본이 있는 글만 포함하며 사이트 문서는 제외한다. 카테고리 필터 후 페이지를 나누고 다중 배정 때문에 글이 중복되지 않아야 한다. 잘못된·없는 카테고리는 404다. 페이지 이동은 선택한 카테고리를 유지한다.
- 표시 항목을 끄면 홈의 카테고리 탐색·배지를 숨기며 저장된 배정과 유효한 카테고리 링크의 조회는 유지한다. 공개 글 상세는 이 설정과 무관하게 앱 카테고리를 보여 준다. 공개 화면은 Notion 원문 태그를 보여 주지 않으며 원문 태그는 revision에 보존한다. RSS의 GUID는 유지하며 최신순·게시 날짜는 원래 작성 시각을 우선하고, 값이 없으면 최초 게시 시각을 따른다.
- 카테고리 삭제는 해당 행을 잠근 뒤 배정 여부를 확인하고, FK도 배정된 카테고리 삭제를 막는다. 기존 `PostRepository.save`는 게시 상태만 쓰고 동기화는 `post_category`·`series_post`를 쓰지 않으므로, 동기화·발행이 카테고리·시리즈를 덮어쓰지 않는다.
- **분류 저장:** 글 하나의 카테고리 선택·시리즈 선택·원문 태그 전환을 한 번에 저장하며, 성공이 아닌 결과는 아무것도 바꾸지 않는다. 원문 태그 후보는 공개 글이면 공개본, 그 밖의 글이면 최신 revision의 태그다. 고른 원문 태그는 대소문자 구분 없이 같은 이름의 카테고리를 쓰고, 없으면 마지막 표시 순서 뒤에 새로 만들어 그 글에 추가로 배정한다. 이름이 50자를 넘는 원문 태그는 보여 주되 옮기지 않는다. 관리자가 저장하기 전에는 원문 태그가 공개 탐색에 들어가지 않는다.
- **공개 검색:** 공개본 revision의 제목·요약에서 대소문자 구분 없이 부분 일치로 찾으며 `%`·`_`는 문자 그대로다. 카테고리 하나와 함께 적용하고 같은 조건으로 개수와 쪽을 나눈다. 미발행 변경·비공개·보관 글과 사이트 문서는 대상이 아니다. 검색어는 공백 제거 후 1~100자다.

### 시리즈

- 관리자는 제목·설명과 소속 글 전체의 순서를 한 번에 저장한다. 빠진 글은 시리즈에서만 빠지고, 다른 시리즈의 글은 그 시리즈에서 옮겨 온다. 분류 저장으로 시리즈를 바꾼 글은 새 시리즈의 마지막에 놓인다. 시리즈 저장은 마지막 저장이 우선한다.
- 공개 시리즈 목록·시리즈 화면·글의 시리즈 목차·이전/다음은 공개본이 있는 글만으로 순번과 개수를 계산하며 사이트 문서를 뺀다. 공개 글이 없는 시리즈는 목록에서 빠지고 시리즈 화면은 404다. 공개 목록은 제목·ID 순이며 첫 공개 글의 공개본에 보관한 표지가 있을 때만 대표 이미지를 표시한다. 제목은 공개본 revision에서 읽는다.
- 관리 화면의 소속 글 수와 시리즈 위치는 비공개·보관 글을 포함한 전체 소속 기준이다.

### 공개와 동기화 규칙

- 글을 제공하려면 **`PostPublication`이 공개이고 공개본 revision을 읽을 수 있어야 한다.** 비공개·보관·없는 ID·UUID가 아닌 ID는 404, 사이트 설정·표현 자산이 없거나 읽을 수 없는 revision은 503이다.
- 공개 HTML 경로는 `GET /`(글 목록), `GET /posts/{postId}`(내부 UUID), `GET /series`(시리즈 목록), `GET /series/{seriesId}`(시리즈)이다. RSS는 `GET /feed.xml`, 공개 파일은 `GET /media/{mediaKey}`다. 제목 기반 경로·slug·별칭을 만들지 않는다. 관리 경로는 `/admin/**`이며 조회는 `GET`, 새로고침·발행·발행 취소·보관·복원은 `POST`만 받는다.
- 경로는 애너테이션 컨트롤러로만 선언한다. 컨트롤러의 HTTP 메서드·경로는 [REST Docs 테스트](development.md#api-변경)에서 실제 요청으로 검증한다. 로그인 제출(`POST /admin/login`)·로그아웃(`POST /admin/logout`)은 `AdminSecurityConfig`가 소유하고 보안 체인 테스트에서 검증한다.
- **발행:** 미리보기가 준 `revisionId`와 `generation`을 함께 보낸다. 잠금 안에서 없음·보관됨·같은 revision으로 이미 공개(`AlreadyPublished`)·generation 또는 최신 revision 불일치(`StaleRevision`)·파일 미보관(`MediaNotReady`) 순으로 판정한다. 같은 revision이 이미 공개이면 generation 비교보다 먼저 `AlreadyPublished`일 수 있다. 검토하지 않은 revision은 공개되지 않는다.
- **발행 취소·보관:** 기대 버전 없이 항상 성공하며 Notion 없이 DB만 쓴다. 이미 비공개여도 generation을 올려 진행 중인 발행 요청을 무효로 만든다. 복원은 비공개로 되돌린다.
- **동기화는 초안만 만든다.** 최신 revision을 추가하고 포인터를 옮기며 공개 여부와 공개본 revision을 건드리지 않는다. 새 revision은 모든 업로드 파일의 보관이 끝난 뒤에만 만든다. 파일은 revision마다 새로 내려받고 SHA-256이 같으면 한 번만 저장하며, 이미 저장된 파일의 바이트·형식·저장 시각은 이후 가져오기가 바꾸지 않는다.
- **파일:** Notion 업로드 파일(`SourceHosted`)만 PostgreSQL에 바이트로 보관하고 `External`은 그대로 둔다. revision마다 `post_revision_media`에 원본 키와 보관 키를 묶는다. 레거시나 부분 이전의 누락 파일은 보관 키가 비어 있다. 복구는 그 행이 저장한 자기 URL, 또는 소스 revision이 정확히 같을 때의 새 URL로만 시도하며 만료되었으면 비어 있을 수 있다. 비어 있는 파일은 화면에서 사용할 수 없다는 표시로 렌더링하고 원본 URL로 대체하지 않으며 발행을 막고 누락 파일 수로 보인다. 공개 `/media`는 공개본 revision이 참조하는 파일만, 관리 미리보기는 모든 revision의 파일을 제공한다.
- **글 작성은 Notion 전용이다.** 앱은 Notion 페이지를 만들거나 고치지 않는다. 카탈로그 스캔이 글 데이터베이스에서 소스 문서를 찾으면 그때 Post를 등록하고 `PostId`를 정한다. 등록 전에 `PostId`를 예약하거나 요청 마커를 기록하지 않는다. 관리 화면은 Notion 편집 링크만 제공한다. Notion 쿼리의 `POST` 호출은 읽기 작업이다.
- **이전 데이터:** 시작할 때 한 번 [레거시 이전](#레거시-글-이전)이 실행된다. 이후 Notion의 `public_url`·`in_trash`·이동·`403`·`404`·타임아웃은 동기화 실패 종류로만 기록한다.
- 동기화는 갱신 시각이 지난 `SyncTarget`만 처리한다. 카탈로그 스캔은 별도 고정 지연 스케줄러가 실행하며 등록만 하고 해제하지 않는다.
- 스케줄러는 대상마다 `RuntimeException`을 격리해 작업 종류·예외 타입만 기록하고 다음 대상을 계속한다. 원인에 인터럽트가 있거나 그 밖의 `Throwable`이면 원래 예외를 전파한다. 스케줄러를 활성화한 인스턴스는 하나여야 한다.
- 관리자 새로고침 실패는 결과 종류로 답하고 작업·예외 타입·가장 안쪽 원인 타입만 진단 로그로 남긴다. 예외 메시지·스택·Notion 응답 원문은 기록하지 않는다.
- 본문의 `SourceDocument` 링크는 이 앱에서 공개 상태인 글만 내부 링크로 만든다. 비공개·알 수 없는 대상은 링크 없이 저장된 원래 표시(URL)를 유지하고, 명시적 외부 URL은 그대로 외부 링크다. 인라인 데이터베이스의 읽을 수 있는 행은 Notion `public_url`과 무관하게 가져오며 선택한 열·필터는 원본 설정을 따른다.
- Notion 서식 텍스트의 `/{pageId}`와 `/p/{pageId}` 링크는 페이지 UUID를 확인하고 쿼리와 블록 앵커를 유지한 Notion HTTPS 주소로 저장한다. 다른 상대 주소나 HTTP(S)가 아닌 링크는 허용하지 않는다.
- 스냅샷 JSON에는 논리적 `kind`와 `schemaVersion`만 저장한다. 구현 클래스 이름·Jackson default typing·Notion 원본 응답을 저장하지 않는다.
- 블록 스타일은 의미 값만 저장한다. CSS·JavaScript·`<head>` 조각을 Notion에서 받거나 저장하지 않고, 표현은 등록된 프로필과 신뢰된 자산만 사용한다.
- 관리 화면은 관리자 아이디·비밀번호 설정이 하나라도 비면 닫힌다(`403`). 인증 설정은 `config`의 보안 설정 안에 두고 포트·유스케이스·모델은 인증 방식을 알지 못한다.

### 레거시 글 이전

- `MigrateLegacyPostsService`가 시작 시 웹 서버와 스케줄러보다 먼저 실행되고, 소스에 연결된 모든 글 중 아직 관리되지 않는 글을 `PostPublication`으로 가져온다. 실패하면 앱이 시작하지 않는다.
- 이전에 실제로 공개되던 글(활성 구성원·`PUBLISHED`·저장본 있음)만 같은 스냅샷의 복사본을 공개본으로 공개한다. 나머지는 비공개다. 기존 UUID·최초 게시 시각·히스토리와 실효 공개 상태를 보존한다.
- 레거시 테이블과 행은 읽기만 하고 수정·삭제하지 않는다. 이미 관리 중인 글은 건너뛰므로 다시 실행해도 변하지 않는다.

### 관리자 글 마이그레이션

- 기존 `blog` BC의 Post로 이전한다. 제목·본문·공개 결정의 의미와 운영자가 같고, 이전 매핑과 원래 작성 시각은 글의 생명주기를 따른다. 서버가 처리할 항목과 운영자에게 보여 줄 진행 결과는 애플리케이션의 영속 작업 상태로 저장한다. 이 상태는 Post의 가져오기·발행 규칙을 결정하지 않는다.
- 관리자는 원본 DB 링크에서 읽을 수 있는 데이터 소스와 속성을 확인하고 제목·요약·원문 태그·작성일을 매핑한다. 데이터 소스가 여러 개면 하나를 명시적으로 선택한다. 기존 글 DB 설정은 바꾸지 않고 원본 Notion 페이지도 만들거나 수정하지 않는다.
- 입력 주소는 Notion HTTPS 주소 또는 식별자만 허용한다. 주소에서 ID만 추출하고 토큰은 고정 Notion API 호스트로만 보낸다. 화면은 원본 DB·연동 관리·공식 권한 안내 바로가기를 제공하며 토큰을 받거나 보여 주지 않는다.
- 시작 요청에서 원본 목록을 검증하고, 매핑과 글별 대기 항목을 한 트랜잭션으로 저장한다. 접수한 작업은 서버 스케줄러가 처리하며, 관리 화면은 저장한 진행과 결과만 읽는다. 탭을 닫거나 로그인 세션이 끝나도 접수한 작업은 실행된다. 작업 이력은 한 페이지에 20개씩 읽는다.
- 서버는 글을 처리하는 동안 30초마다 현재 토큰의 선점 만료 시각을 5분 뒤로 연장한다. 작업자가 중단되면 마지막으로 연장한 선점이 만료된 뒤 다른 작업자가 이어받을 수 있다. 원본과 파일을 트랜잭션 밖에서 읽은 뒤 작업 행을 잠그고 토큰을 다시 확인한다. 이 쓰기 트랜잭션에서 초안·파일·매핑과 가져온 결과를 함께 저장한다. 토큰이 교체됐으면 초안과 결과를 쓰지 않는다. 입력 데이터의 저장 실패는 롤백 후 해당 항목의 실패 결과로 기록한다.
- 일시 정지는 이미 시작한 글의 결과가 저장되거나 서버가 만료된 토큰을 작업 행 잠금 아래 무효화한 뒤 적용된다. 상태 조회는 처음 화면을 연 뒤 변경된 결과와 현재 선점된 행을 받으며, 정지가 끝나거나 작업이 완료되면 자동 조회를 멈춘다. 재시도는 대기 항목이 없고 실패 항목이 남아 있을 때만 실패한 항목을 대기로 바꾸고 재개한다.
- 재실행 시 같은 소스 바인딩이 있는 글은 비공개·보관·레거시 여부와 관계없이 수정하지 않고 건너뛴다. 같은 원본을 동시에 등록하면 유일 제약과 쓰기 트랜잭션 롤백으로 중복을 막는다. 제목이 같아도 원본 페이지 ID가 다르면 다른 글이다.
- 새 글은 읽을 수 있는 본문과 보관한 파일을 초안으로 등록한다. 개별 블록의 변환 오류나 접근 불가, 개별 파일 보관 실패는 누락 표시와 함께 부분 이전 결과로 알린다. 페이지 자체나 최상위 본문을 조회할 수 없으면 등록하지 않는다. 기존 글의 ID·내용·공개본·작성일·분류·시리즈와 사이트 설정을 바꾸지 않는다. 새 글의 발행은 기존 미리보기·발행 계약을 따른다.
- 제목은 title 또는 rich_text, 요약은 rich_text, 원문 태그는 multi_select 또는 select, 작성일은 date 또는 created_time만 매핑한다. 속성 ID·타입·데이터 소스의 직계 행 여부를 서버에서 확인한다. 선택한 제목이나 작성일이 비었거나 잘못되면 해당 글의 이전은 실패한다. 선택하지 않은 작성일은 NULL로 보존한다.
- 작성일 범위는 시작값을 쓴다. 날짜만 있으면 UTC 자정, 시각과 offset이 있으면 해당 Instant, 시간대만 있으면 그 시간대, 시간대 없는 시각은 UTC로 변환한다. `post.authored_at`은 신규 이전 등록 때만 저장하고 후속 동기화·발행·재이전으로 바꾸지 않는다. 실제 `first_published_at`은 최초 발행 때 별도로 기록한다. 목록·본문·시리즈·RSS는 작성일 우선 날짜를 사용한다.
- 이전 매핑은 Post의 자식 저장 상태로 남기고 후속 새로고침·스케줄 동기화에도 사용한다. 원본 이동·속성 삭제·타입 변경·접근 오류는 동기화 실패로 기록하며 기존 공개본은 유지한다. 운영 글 DB 설정으로 이전 매핑을 덮어쓰지 않는다.
- 부분 이전은 최초 등록에만 적용한다. 이후 새로고침과 스케줄 동기화는 기존 검증을 적용한다. 부분 리비전에는 별도 원본 리비전 키를 저장해 원본 수정 시각이 같아도 완전한 리비전을 새로 가져올 수 있다.
- 먼저 성공한 글은 유지하고 등록에 실패한 글은 재시도할 수 있다. 인터럽트는 일반 실패로 처리하지 않는다. 새 소스의 동시 등록은 바인딩 유일 제약과 트랜잭션 롤백으로 중복을 막고, 충돌 후 기존 바인딩을 다시 읽어 건너뛴다.
- 글별 실패와 부분 이전 결과에는 서버가 정한 실패 단계와 사유를 표시한다. 확인 가능한 블록 UUID·HTTP 상태·파일 크기 제한을 함께 표시하며, 원본 응답·예외 원문·서명 URL·토큰은 표시하지 않는다.
- 최초 게시 시각에 원래 작성일을 대입하는 대안은 실제 발행 이력의 의미를 바꾸므로 쓰지 않는다. 매핑을 저장하지 않는 일회성 가져오기는 다음 새로고침에서 요약·태그가 달라지므로 쓰지 않는다.

### Notion 설정 데이터 소스

`NOTION_SETTINGS_DATA_SOURCE_ID`의 데이터 소스를 API 버전 `2026-03-11`로 끝까지 조회한다. 다른 API 버전으로는 시작하지 않는다. 글 데이터 소스는 `notion.posts.*`(`NOTION_POSTS_*`)로 따로 지정하며 속성은 ID로 가리킨다. 데이터 소스 ID가 비면 카탈로그 스캔이 설정 오류로 실패한다.

| 속성 | 타입 | 규칙 |
| --- | --- | --- |
| `Key` | title | `rootPage`, `header`, `footer`, `head` 중 하나 |
| `Kind` | select | `page`, `blocks`, `head` 중 하나 |
| `Enabled` | checkbox | `true`인 첫 번째 같은 key 행만 적용 |
| `Page` | rich text | Notion page URL 또는 32자리 page ID |
| `Data` | rich text | `head` 행의 JSON 객체 |

- `rootPage`(`Kind=page`)는 선택이다. 있으면 레거시 루트 문서를 `/posts/{postId}`로 유지하고 사이트 문서(루트·헤더·푸터)는 목록·RSS에서 제외한다.
- `header`·`footer`(`Kind=blocks`)는 공개 상태이고 공개본을 읽을 수 있을 때만 렌더링하고, 아니면 본문을 실패시키지 않고 생략한다.
- `head`의 JSON은 `siteName`, `defaultDescription`, `languageTag`, `faviconAssetKey`, `presentationProfileKey`만 허용한다. 다른 필드·HTML·CSS·JavaScript·원격 자산 URL은 거부한다.

### 여러 루트를 함께 쓰는 업무

다음 업무는 불변식 때문에 한 쓰기 트랜잭션에서 여러 루트를 바꾼다. 범위를 넓히거나 나누지 않는다.

- **글 반영(`ApplyImportedPostService`):** Post의 revision·미디어 바인딩·최신 포인터와 SyncState 성공 기록. 소스 조회는 트랜잭션 밖에서 하므로 잠금 안에서 보관 여부를 다시 판정하고, 보관됐거나 관리되지 않는 글이면 파일·revision·포인터·일정을 쓰지 않는다(`NotFound`). 동기화 실패 기록도 같은 잠금·판정 뒤에만 쓴다. 같은 소스 revision이면 변경하지 않는다.
- **글 등록(`RegisterPostService`):** Post 등록과 SyncState 예약. 한 페이지는 하나의 `PostId`에 연결한다.
- **마이그레이션 글 반영(`ApplyMigratedPostService`):** 새 Post의 바인딩·작성일·소스 매핑·파일·불변 revision·최신 포인터와 SyncState 성공 기록을 글 하나의 트랜잭션으로 저장한다. 저장 직전 바인딩을 다시 확인하며 기존 바인딩이면 아무것도 바꾸지 않는다. 저장 실패는 전체를 롤백하고 외부 조회·다운로드는 이 트랜잭션 밖에서 한다.
- **사이트 설정 적용(`ApplyImportedSiteConfigurationService`):** SiteConfiguration 저장, 첫 적용이면 `site_configuration.publication_id`가 참조할 빈 BlogPublication 생성, 사이트 문서의 Post 등록과 SyncState 예약, 설정 SyncState 성공 기록.
- **레거시 이전(`MigrateLegacyPostsService`):** 대상 글 전체의 Post 등록·복사 revision·SyncState 예약을 `migrate()` 한 번의 트랜잭션에서 처리한다.
- **분류 저장(`PostClassificationService.save`):** 새 Category(0개 이상), 지금 시리즈와 대상 시리즈, Post의 카테고리 연결. "분류 저장" 한 번이 부분 반영되지 않고, 옮긴 원문 태그가 글에 배정까지 되어야 한다. category 행 → series 행 → `post_publication` 행 순서로 잠근 뒤 잠근 글의 현재 공개 상태로 원문 태그 후보를 다시 판정하고 나서 처음 쓴다. 시리즈 이동은 지금 시리즈에서 빼는 쓰기를 먼저 한다.
- **시리즈 저장(`SeriesManagementService.save`):** 대상 Series와, 옮겨 오는 글을 가진 다른 Series. 글당 0..1 소속을 지키며 옮기려면 함께 바꿔야 한다. 관련 series 행을 ID 순서로 잠그고 다른 시리즈에서 빼는 쓰기를 먼저 한다. 잠그지 못한 시리즈가 그사이 같은 글을 가져가면 유일 제약 위반을 `SeriesMembershipConflictException`으로 바꿔 전체를 롤백한다.
- **RSS 조회(`GetPublicFeedService`):** 설정·공개 글·공개본 revision을 `REPEATABLE_READ` 읽기 전용 트랜잭션 하나에서 읽는다.

관리되는 같은 글에 대한 발행·발행 취소·보관·복원·동기화 반영·동기화 실패 기록·동기화 일정 취소는 `post_publication` 행 잠금으로 직렬화한다. `sync_state`를 함께 쓰는 경로는 이 잠금을 먼저 잡는다. 관리되지 않는 ID의 일정 취소는 잠글 행이 없으므로 남은 일정만 삭제하며, 새 등록과의 동시 실행은 이 행 잠금의 보장 대상이 아니다. 동일 소스의 동시 동기화는 단일 스케줄러 실행으로도 줄인다. 여러 인스턴스에서 스케줄러를 실행하려면 DB 잠금·lease를 먼저 설계한다.

## 패키지 배치와 조립

`BlogApplication` 아래 `blog` 한 BC에 루트 8개를 등록한다. `post.Post`, `publication.BlogPublication`, `site.SiteConfiguration`, `presentation.PresentationProfile`, `sync.SyncState`, `home.HomeConfiguration`, `category.Category`, `series.Series`다.

- `SourceDocumentRef`처럼 공유하는 값은 `blog/domain`에, 블록은 `post/block`에 둔다. 저장용 조회 모델은 `application/model`에, 출력 계약은 `persistence`·`source`·`presentation`·`diagnostics`에 둔다.
- `blog/adapter/inbound`의 `web`은 공개·관리 HTTP와 Thymeleaf·RSS·파일을, `scheduling`과 `startup`은 예약 작업과 기동을 맡는다. 뷰 모델은 `web/view`에 둔다. 앱 루트 `adapter/inbound/web`은 보안 헤더·404·로그인 처리를 맡는다.
- `blog/adapter/outbound`의 `notion`·`media`·`persistence`·`presentation`·`diagnostics`를 구분한다. 설정은 `@ConfigurationProperties`로 바인딩한다. `ApplicationConfig`에서 만든 `Clock`을 주입하고 `Instant.now()`를 직접 호출하지 않는다.
- 루트와 저장소의 대응은 Post-`PostRepository`, BlogPublication-`PublicationRepository`, SiteConfiguration-`SiteConfigurationRepository`, PresentationProfile-`PresentationProfileRepository`, SyncState-`SyncStateRepository`, HomeConfiguration-`HomeConfigurationRepository`, Category-`CategoryRepository`, Series-`SeriesRepository`다.

## 의존 규칙

- Notion API DTO와 Spring HTTP 클라이언트(`RestClient`·요청 팩토리)는 `adapter/outbound/notion`에만 둔다. JDK `HttpClient` 같은 HTTP 전송은 Notion API 호출(`notion`)과 파일 내려받기(`media`) 출력 어댑터에만 둔다. 파일 내려받기는 Notion 토큰을 붙이는 클라이언트를 쓰지 않고 인증·쿠키 헤더를 보내지 않는다. JSON 처리는 Notion과 `persistence` 출력 어댑터 안에 둔다. 도메인·애플리케이션은 Notion ID·DTO·응답을 알지 못한다.
- 새 경로의 노출 범위, 기술 의존 위치와 시각 사용을 리뷰한다. 저장 JSON에 구현 클래스 이름이 없고 과거 스냅샷을 읽을 수 있는지 코덱의 인코딩·디코딩 결과로 확인한다.

## 트랜잭션

[공통 트랜잭션 규칙](../../../docs/architecture.md#트랜잭션)에 다음 조건을 적용한다.

- 쓰기 서비스(`Apply*`, `Register*`, `Publish*`, `Cancel*`, `Migrate*`)와 관리 명령 서비스(`CategoryManagementService`, `SeriesManagementService`, `PostClassificationService`, `HomeConfigurationService`)의 명령은 쓰기 `@Transactional`, 조회 서비스(`GetPublicPostService`, `AdminPostQueryService`, `SynchronizationQueryService` 등)는 `@Transactional(readOnly = true)`를 쓴다. `GetPublicFeedService`는 `REPEATABLE_READ` 읽기 전용이다. 관리되는 글의 발행·취소·보관·복원, 글 반영과 그 실패 기록, 동기화 일정 취소는 `post_publication` 행을 잠근 쓰기 트랜잭션 안에서 보관 여부까지 판정한다. 트랜잭션 밖에서 읽은 보관 여부로 쓰기를 결정하지 않는다.
- Notion·파일 서버를 호출하는 `Synchronize*Service`, `PostMigrationService`, `MigrationJobsService`는 트랜잭션을 열지 않는 오케스트레이터다. 공개 조회는 Notion을 호출하지 않는다. 외부 HTTP 호출 동안 DB 트랜잭션을 유지하지 않고 조회·선점·저장 트랜잭션을 나눈다. 마이그레이션 초안 저장은 작업 행을 먼저 잠그고 가져오기 결과까지 같은 트랜잭션에 쓴다. 스케줄러는 갱신 대상 조회와 서비스 호출만 한다.
- Exposed의 `ExposedSQLException`은 검사 예외다. 여러 저장 작업을 묶을 때는 `@Transactional(rollbackFor = [Exception::class])`를 명시하고 원인을 보존해 전체를 롤백한다.
- 여러 루트를 원자적으로 쓰면 [잠금 순서와 실패 범위](#여러-루트를-함께-쓰는-업무)를 함께 갱신한다.
