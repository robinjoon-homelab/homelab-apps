# Agent Docs 네이티브 클라이언트

Android 8.0(API 26) 이상과 Apple Silicon macOS에서 Compose Multiplatform UI를 사용한다. [서버와 웹](../README.md)은 별도 Gradle 빌드로 유지한다. 실제 데이터에는 [접근 제어 기준](../README.md#사용-범위)을 적용한다.

## GitHub 로그인

웹 [S-01](https://agent-docs.homelab.robinjoon.xyz/s/agent-docs/d/4c698519-aad9-4d18-95f0-9140098fa3fd?flowScreen=tjgoeqailg)과 같은 GitHub 인증을 사용한다. 앱에서 서버 주소를 확인하고 ‘GitHub로 로그인’을 누른다. 시스템 브라우저에서 GitHub 인증을 마치면 앱이 응답을 확인하고 해당 계정의 스페이스를 연다. 브라우저에서 GitHub 인증을 마쳐도 서버의 초대·접근 조건을 충족해야 한다. 앱을 다시 열면 저장된 Agent Docs 세션을 서버에서 확인한다. 마지막 사용 후 약 30일이 지나 만료됐으면 다시 로그인한다. 로그아웃하면 저장된 세션도 삭제된다. 서버나 보안 저장소에 일시적으로 연결할 수 없으면 세션을 유지하고 재시도하거나 로컬 문서를 열 수 있다.

GitHub 비밀번호나 토큰은 앱에 저장하지 않는다. Android는 Android Keystore 키로 세션을 AES-GCM 암호화해 `noBackupFilesDir`에 원자적으로 교체한다. macOS는 로그인 키체인에서 앱 데이터 디렉터리별로 분리된 항목을 사용한다. 버전 1.0.0은 세션을 저장하지 않았으므로 1.1.0으로 업데이트한 뒤 처음 한 번은 로그인해야 한다.

- Android는 `xyz.robinjoon.agentdocs.client://oauth/callback`으로 기존 앱에 복귀한다. 브라우저에서 뒤로 돌아오면 대기를 종료한다.
- macOS는 `http://127.0.0.1:<임시 포트>/oauth/callback`에서만 응답을 받는다. 브라우저 탭을 닫았다면 앱에서 취소한다.
- 로그인 대기는 10분 후 종료된다. 실패하거나 취소한 뒤에는 앱에서 다시 시작한다. 이전 탭의 응답은 새 로그인에 사용하지 않는다. 로그인 주소와 복귀 주소의 쿼리는 로그나 오류 보고에 넣지 않는다.

## macOS 키체인 재승인

1.2.2부터 자동 복원과 백그라운드 저장·삭제는 인증 창을 열지 않는다. 로그인 키체인이 잠겼거나 접근 승인이 필요하면 앱에서 직접 재승인할 때만 macOS가 인증을 요청할 수 있다. 취소하거나 거부해도 기존 항목은 유지한다. 앱은 키체인의 접근 제어나 인증서 신뢰 설정을 바꾸지 않는다.

## macOS 탐색

창의 뒤로·앞으로 버튼 또는 ⌘[·⌘]로 방문한 위치 사이를 이동한다. 앱 창에 포커스가 있을 때 마우스 부가 버튼 4는 뒤로, 5는 앞으로 이동한다. macOS가 별도 페이지 스와이프 이벤트를 보내는 설정에서는 트랙패드로도 이동한다. 시스템이 가로 스크롤만 전달하면 문서와 표의 가로 스크롤을 유지한다.

## 파일과 글꼴

[S-04](https://agent-docs.homelab.robinjoon.xyz/s/agent-docs/d/4c698519-aad9-4d18-95f0-9140098fa3fd?flowScreen=trn4f9qp9n)에서 편집 권한이 있으면 Mac에서 편집기에 포커스를 두고 ⌘O로 파일을 선택하거나 Finder에서 끌어 놓는다. ⌘V로 복사한 파일이나 이미지를 첨부한다. 일반 텍스트는 기존 편집기가 처리한다. ⌘W로 창을 닫으면 저장을 마친 후 종료한다.

파일 하나는 최대 20MiB, 한 번에 읽는 파일의 합계는 최대 21MiB다. 폴더를 선택하면 최상위 폴더 이름을 빼고 하위 경로를 보존한다. Mac에서는 심볼릭 링크를 건너뛴다. 빈 파일은 폴더 가져오기에서만 전달한다. 서버의 21MiB 요청 제한에는 multipart 형식에 필요한 데이터도 포함된다.

웹의 기본 글꼴인 [Pretendard Variable 1.3.9](https://github.com/orioncactus/pretendard/tree/v1.3.9)를 원본 그대로 포함한다. 배포 시 [SIL Open Font License 1.1](composeApp/src/commonMain/composeResources/files/Pretendard-LICENSE.txt)을 글꼴과 함께 유지한다.

## 검증과 실행

이 디렉터리에서 JDK 25와 Android SDK를 사용한다. SDK에 Android 37.1 플랫폼, Build Tools 36.0.0, Platform Tools를 설치한다. Homebrew 설치 예시는 다음과 같다.

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 25)
export ANDROID_HOME=/opt/homebrew/share/android-commandlinetools
sdkmanager 'platforms;android-37.1' 'build-tools;36.0.0' platform-tools
./gradlew checkArchitecture desktopTest testAndroidHostTest :androidApp:testDebugUnitTest :desktopApp:test
./gradlew :androidApp:installDebug
adb shell am start -W -n xyz.robinjoon.agentdocs.client/.MainActivity
./gradlew :desktopApp:run
```

Android 설치와 실행에는 기기나 에뮬레이터 한 대가 필요하다. 호스트 테스트는 JVM에서 실행한다. Android 저장 경로는 `noBackupFilesDir`, macOS는 `~/Library/Application Support/Agent Docs`다. Android에서 HTTP 평문 통신을 허용하지 않는다.

## 세션 저장소 검증

테스트 전용 Android 에뮬레이터를 연결하고 `./gradlew :shared:connectedAndroidDeviceTest`를 실행한다. 테스트 앱의 전용 디렉터리에서 암호문 교체, 변조 거부, 삭제를 확인한다.

macOS에서 `AGENT_DOCS_TEST_KEYCHAIN=1 ./gradlew :shared:desktopTest --tests '*MacSessionVaultTest' --rerun`을 실행하면 임시 디렉터리 전용 키체인 항목으로 각 단계마다 새 JVM을 열어 저장·복원·갱신·삭제를 확인한다. 키체인 접근 설정은 변경하지 않는다.

## 로컬 패키지

Apple Silicon Mac에서 `./package-local.sh`를 실행한다. 구조 검사와 두 플랫폼의 호스트 테스트를 실행하고 서명, APK 정렬, macOS 실행 파일과 JVM의 arm64 아키텍처, DMG 무결성을 확인한다. 종료 시 두 파일의 SHA-256과 절대 경로를 출력한다.

- `androidApp/build/outputs/apk/debug/androidApp-debug.apk`는 Android 디버그 키로 서명한다. 다른 키로 서명된 기존 앱 위에 설치할 수 없다. 앱 삭제 시 로컬 문서도 삭제된다.
- `desktopApp/build/compose/binaries/main/dmg/Agent Docs-arm64.dmg`와 내부 앱은 `AGENT_DOCS_MAC_SIGN_IDENTITY`를 지정하지 않으면 임시 서명(ad hoc)을 사용한다. 설치된 코드 서명 인증서가 없으면 업데이트 간 동일한 서명 신원을 유지할 수 없어 기존 키체인 항목의 자동 접근 허용을 보장할 수 없다.
- 기존 서명 신원을 유지하려면 `AGENT_DOCS_MAC_SIGN_IDENTITY`에 설치된 동일한 코드 서명 인증서의 이름 또는 지문을 지정하고 `./package-local.sh`를 실행한다. 빈 값, `-`, 서명 실패 시 빌드가 중단된다. 이 스크립트는 인증서 생성이나 공증을 하지 않으며 다른 Mac에서 실행이 차단될 수 있다.

[클라이언트 CI](../../../.github/workflows/agent-docs-client.yml)는 같은 명령으로 패키지를 생성한다. 클라이언트 경로만 바꾸면 서버 이미지를 만들지 않는다. 설치 후 새 로컬 문서를 편집하고 저장한 다음 앱을 종료하고 다시 열어 저장 내용이 유지되는지 확인한다.
