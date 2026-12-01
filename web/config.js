// 웹 앱 연결 정보. 모두 브라우저에 공개돼도 되는 값이다 (비밀 키는 절대 넣지 말 것).
// Firebase 콘솔 → 프로젝트 설정 → 내 앱 → "모아 웹"
export const firebaseConfig = {
  apiKey: "AIzaSyADZ7OMzHchmGccJDiBG2yf3vjL3fv6LOY",
  authDomain: "team-reminder-95157.firebaseapp.com",
  projectId: "team-reminder-95157",
  storageBucket: "team-reminder-95157.firebasestorage.app",
  messagingSenderId: "432476224139",
  appId: "1:432476224139:web:d8ae3bb36bc2fa3801f28e",
};

// 카카오 로그인: 카카오 디벨로퍼스 → 내 애플리케이션 → 앱 키 → "REST API 키" (로그인 주소에 그대로 보이는 공개 값).
// 비어 있으면 카카오 버튼이 안 보인다. Client Secret은 여기 넣지 말 것 (서버 비밀값으로만).
export const kakao = { restKey: "e4d0a6ff1b156ee1ea31e811fb6940cb" };

// 네이버 로그인: 네이버 개발자센터 → 내 애플리케이션 → "Client ID" (로그인 주소에 그대로 보이는 공개 값).
// 비어 있으면 네이버 버튼이 안 보인다. Client Secret은 여기 넣지 말 것 (Supabase 비밀값으로만).
export const naver = { clientId: "bmDYX5XsyXPzlKI3ycdf" };

// 대외활동 공고 풀: '모아 공고 풀' 시트에 붙인 Apps Script 웹 앱 URL (…/exec). 읽기 전용 공개 목록.
// 비어 있으면 대외활동 탭에 "준비 중"이 보인다 (이 컴퓨터 localhost에서는 dev-activities.json 예시를 씀).
export const activities = { url: "https://script.google.com/macros/s/AKfycbwIL1_a5U0pL1Q9yl7x5aosZ0wmIIuT3P5MW_7rXsiB6Hc7unj5RFpud2_n7tkEDne1tg/exec" };

// 대외활동 목록 광고 (Google AdSense). 사이트 승인 후 AdSense → 광고 → 광고 단위(디스플레이)에서 받은 값을 넣는다.
// 비어 있으면 광고 자리에 "모아 안내"(요금제) 카드가 보인다. client는 "ca-pub-…", slot은 숫자.
export const adsense = { client: "ca-pub-2186303001678633", slot: "" }; // slot은 사이트 승인 후 광고 단위를 만들고 넣는다

// 채팅 첨부파일 (Supabase Storage 공개 버킷). 공개용(publishable) 키.
export const supabase = {
  url: "https://hmsgclgjmbtwsuruqakt.supabase.co",
  key: "sb_publishable_Jec_61PXzodtcq1Wa6AO5A_473NRBR4",
  bucket: "team-files",
};
