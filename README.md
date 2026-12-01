# 모아 — 일정은 모아가 챙길게요

개인 일정·팀 공지·채팅·대외활동 공고를 한곳에서 관리하는 안드로이드 앱 + 웹 서비스입니다.
대학생 팀플·알바·동아리처럼 여러 그룹에 속한 사람을 위해 만들었어요.

- 웹: https://team-reminder-95157.web.app
- 안드로이드 APK: 웹의 다운로드 페이지에서 받을 수 있어요 (스토어 없이 배포 중)

## 주요 기능

| 기능 | 설명 |
|---|---|
| 내 일정 | 오늘·이번 주 할 일, 달력, 보관함(완료·휴지통 7일 보관) |
| 그룹 | 여러 그룹에 동시에 속하기, 초대 코드, 그룹별 이름·직책, 팀 공지 |
| 채팅 | 그룹 채팅, 사진·파일 공유, 채팅방 서랍(사진·파일·링크 모아 보기) |
| LMS 연결 | 학교 LMS 과제·강의 영상 마감을 내 일정으로 자동 가져오기 (토큰은 기기에만 저장) |
| 대외활동 | 관심 분야별 공고(링커리어 자동 수집), 일정에 바로 추가, 새 공고·마감 3일 전 알림 |
| 알림 | 마감 하루 전·1시간 전, 새 팀 공지, 새 채팅 (안드로이드 + 웹 푸시) |
| 위젯·잠금화면 | 잠금화면 할 일 카드(바로 체크), 빠른 메모, 알림창 타일, 홈 위젯(오늘 할 일·월 달력) |
| 로그인 | 구글·카카오·네이버·이메일, 자동 로그인·아이디 저장 |
| 화면 | Pretendard, 라이트·다크 모드(직접 고르기 가능) |

## 기술 스택

- **안드로이드**: Kotlin, Jetpack Compose (Material 3), WorkManager, App Widget(RemoteViews), Quick Settings Tile
- **웹**: 바닐라 JavaScript(ES 모듈) PWA, 서비스 워커, 웹 푸시
- **백엔드**: Firebase Authentication · Cloud Firestore · Hosting · App Distribution
- **서버 함수**: Supabase Edge Functions (카카오·네이버 로그인, 웹 푸시 예약, LMS 중계), Supabase Storage(채팅 첨부)
- **공고 수집**: Google Apps Script (매일 아침 링커리어 공고 수집 → 공개 읽기 전용 JSON)
- **광고**: Google AdMob (앱), Google AdSense (웹, 승인 대기)
- **디자인**: Figma (디자인 시스템 · 변수 기반 라이트/다크 · 위젯 프로토타입)

## 폴더 구조

```
app/                 안드로이드 앱 (kr.teamreminder.app)
  src/main/java/...  MainActivity(화면), Session(로그인·그룹), TeamTasks(일정), Chat, Lms,
                     Notifier(알림), Surfaces(위젯·잠금화면 카드), QuickMemoActivity, Ads, Plan(요금제)
web/                 웹 앱 (Firebase Hosting으로 배포)
supabase/            Edge Functions와 SQL
대외활동/            공고 수집 Apps Script
디자인/              디자인 제안·점검 문서와 마스코트 이미지
firestore.rules      Firestore 접근 규칙
```

## 직접 빌드하려면

1. Android Studio(JDK 17)로 이 폴더를 엽니다.
2. `local.properties.example`을 `local.properties`로 복사하고 SDK 경로와 필요한 값을 넣습니다.
   - `supabase.url`, `supabase.key`(공개용 publishable 키), `kakao.native`, `naver.id`/`naver.secret`, `activities.url`, `admob.*` 등 — 비어 있으면 그 기능만 꺼집니다.
3. 자신의 Firebase 프로젝트에서 받은 `google-services.json`을 `app/`에 넣습니다.
4. `./gradlew assembleDebug`

비밀 값(서명 키, `local.properties`, `google-services.json`, 서버 비밀값)은 저장소에 올리지 않습니다.
웹의 `web/config.js`에 있는 값은 브라우저에 공개되는 클라이언트용 값입니다.

## 사용한 글꼴

- [Pretendard](https://github.com/orioncactus/pretendard) — SIL Open Font License 1.1 ([licenses/Pretendard-OFL.txt](licenses/Pretendard-OFL.txt))

## 개인정보

[개인정보처리방침](web/privacy.html)
