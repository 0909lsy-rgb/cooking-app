# 무슨 요리게요 — Android (Kotlin WebView)

요리 과정 보고 맞히는 퀴즈 《무슨 요리게요》의 안드로이드 패키징 프로젝트.
최신 `index.html`을 그대로 `app/src/main/assets/index.html`에 넣고
`WebViewAssetLoader`로 로컬 로드하는 얇은 WebView 셸이다.

## 사양

- 패키지명: `com.kindhour.cooking`
- 앱 이름: 무슨 요리게요
- `versionName 1.0.2`, `versionCode 3`
- `minSdk 24`, `targetSdk 35`, `compileSdk 35`
- 로드 주소: `https://appassets.androidplatform.net/assets/index.html`
  (localStorage 점수·등급·도감 기록이 안정적인 보안 오리진에 저장됨)
- `javaScriptEnabled = true`, `domStorageEnabled = true`
- 뒤로가기: 웹뷰 히스토리 먼저, 없으면 종료 확인 다이얼로그

## 안드로이드 전용 브리지

### AndroidShare (카톡/단톡방 공유)

WebView 안에서는 `navigator.share()`가 동작하지 않으므로 네이티브 브리지를 연다.

- `window.AndroidShare.shareText(text)` → `Intent.ACTION_SEND` 공유 시트
  (카카오톡/문자 등 바로 선택 가능)
- `window.AndroidShare.shareImage(base64, fileName, text)` → 등급 카드 PNG를
  FileProvider로 공유
- `window.AndroidShare.saveImage(base64, fileName, mimeType)` → 등급 카드 PNG를
  갤러리(`Pictures/무슨요리게요`)에 MediaStore로 저장

HTML 파일은 수정하지 않는다. 대신 페이지 로드 후 작은 shim을 주입해
페이지의 `navigator.share()` 호출(텍스트/파일 모두)을 위 브리지로 연결한다.
등급 카드의 `<a download>` 폴백(data:/blob: URL)도 `DownloadListener`가 받아
MediaStore에 저장한다.

### 딥링크

`https://0909lsy-rgb.github.io/cooking/?challenge=코드` 링크를 누르면
앱이 설치돼 있을 때 앱으로 열 수 있게 `intent-filter`를 넣었다.
도전 코드는 로컬 주소 뒤에 `?challenge=코드`로 그대로 붙어 같은 5문제
대결 화면이 열린다. 앱 실행 중(singleTop)에 링크를 눌러도 동작한다.

주의: 검증된 App Link가 아니라 일반 VIEW 필터라, 안드로이드가 브라우저와
앱 중 선택창을 띄울 수 있다. 검증 App Link로 만들려면 github.io 도메인에
`assetlinks.json`을 올려야 한다.

외부 링크(`target="_blank"` 포함)는 기본 브라우저로 열린다.

## 인터넷 권한

`INTERNET` 권한은 일부러 넣지 않았다. 퀴즈는 완전 오프라인으로 동작한다.
단, HTML이 Pretendard 폰트를 CDN에서 불러오므로 앱 안에서는 시스템 폰트로
폴백된다. 웹폰트를 앱에서도 쓰고 싶으면 `AndroidManifest.xml`에
`INTERNET` 권한 한 줄을 추가하면 된다.

## 빌드 (GitHub Actions)

`.github/workflows/android-build.yml`이 push 또는 수동 실행 시
Release `.aab` + `.apk`를 빌드해 아티팩트로 올린다.

- `actions/checkout@v4`
- `actions/setup-java@v4` (temurin 17)
- `android-actions/setup-android@v4` (v3는 실패하므로 반드시 v4)
- `gradle/actions/setup-gradle@v4`, `gradle-version: 8.7`
  (저장소에 `gradlew`가 없어도 워크플로가 wrapper를 생성해 빌드)

### 서명 키

시크릿이 없으면 debug 서명으로 빌드된다. 동작 확인용 APK로는 쓸 수 있지만
**Play Console에는 올릴 수 없다.**

정식 서명을 하려면 업로드 키를 만들고 GitHub Secrets 4개를 등록한다.

```bash
keytool -genkeypair -v -keystore cooking-release.keystore \
  -alias cooking -keyalg RSA -keysize 2048 -validity 10000
base64 -w0 cooking-release.keystore   # 이 값을 KEYSTORE_BASE64에 등록
```

| Secret | 값 |
| --- | --- |
| `KEYSTORE_BASE64` | 키스토어 파일의 base64 |
| `KEYSTORE_PASSWORD` | 키스토어 비밀번호 |
| `KEY_ALIAS` | 키 별칭 (예: `cooking`) |
| `KEY_PASSWORD` | 키 비밀번호 |

키스토어 파일과 비밀번호는 잃어버리면 같은 앱으로 업데이트할 수 없으니
안전한 곳에 따로 보관할 것. 저장소에는 절대 커밋하지 않는다
(`.gitignore`에 `*.keystore` 포함).

## HTML 업데이트 방법

새 버전 HTML이 나오면 `app/src/main/assets/index.html`을 교체하고
`app/build.gradle`의 `versionCode`를 올린 뒤 push하면 된다.
저장 키(`museun-yorigeyo-save-v1`)가 같으면 기존 기록이 이어진다.
