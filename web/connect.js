// AI 비서(클로드 등)가 여는 허용 화면의 입구. 요청 값을 이 탭에만 잠깐 적어 두고 모아 첫 화면으로 보낸다.
// 로그인(카카오·네이버는 다른 화면을 다녀온다)이 끝나면 app.js가 읽어서 "허용할까요?" 창을 띄운다.
const want = {};
for (const k of ["response_type", "client_id", "redirect_uri", "code_challenge", "code_challenge_method", "scope", "state", "resource"]) {
  const v = new URLSearchParams(location.search).get(k);
  if (v) want[k] = v;
}
try { sessionStorage.setItem("moa-ai-connect", JSON.stringify({ at: Date.now(), want })); } catch { /* 저장 불가 */ }
location.replace("/");
