// 모아 Firestore 규칙 시험 (에뮬레이터). 정상 사용은 통과, 공격은 막혀야 한다.
import { initializeTestEnvironment, assertSucceeds, assertFails } from "@firebase/rules-unit-testing";
import { readFileSync } from "node:fs";
import { doc, getDoc, setDoc, updateDoc, deleteDoc, getDocs, collection, query, where, addDoc } from "firebase/firestore";

const env = await initializeTestEnvironment({
  projectId: "moa-rules-test",
  firestore: { rules: readFileSync("firestore.rules", "utf8"), host: "127.0.0.1", port: 8085 },
});
let pass = 0, fail = 0;
const t = async (name, p) => { try { await p; pass++; console.log("  ✓", name); } catch (e) { fail++; console.log("  ✗", name, "-", e.message.split("\n")[0]); } };

// 준비: 리더 A의 그룹 T(코드 ABC234), 멤버 B, 외부인 X. 이미 있는 데이터는 관리자로 넣는다
await env.withSecurityRulesDisabled(async (c) => {
  const db = c.firestore();
  await setDoc(doc(db, "teams/T"), { name: "팀", code: "ABC234", ownerUid: "A" });
  await setDoc(doc(db, "codes/ABC234"), { teamId: "T" });
  await setDoc(doc(db, "teams/T/members/A"), { name: "리더", title: "", shown: true });
  await setDoc(doc(db, "teams/T/members/B"), { name: "비", title: "", joinCode: "ABC234", shown: true });
  await setDoc(doc(db, "users/A"), { name: "리더", email: "a@x.com", teamId: "T", role: "owner", teamIds: ["T"] });
  await setDoc(doc(db, "users/B"), { name: "비", email: "b@x.com", teamId: "T", role: "member", teamIds: ["T"] });
  await setDoc(doc(db, "teams/T/tasks/shared1"), { title: "공지", createdBy: "A", shared: true, doneBy: {} });
  await setDoc(doc(db, "teams/T/tasks/privA"), { title: "A개인", createdBy: "A", shared: false });
  await setDoc(doc(db, "teams/T/messages/m1"), { uid: "A", text: "안녕", sentAt: 1 });
  await setDoc(doc(db, "teams/T/messages/m2"), { uid: "A", text: "리더 메시지", sentAt: 2 });
});
const A = env.authenticatedContext("A").firestore();
const B = env.authenticatedContext("B").firestore();
const X = env.authenticatedContext("X").firestore();
const anon = env.unauthenticatedContext().firestore();

console.log("정상 사용");
await t("멤버 B가 그룹·공지·채팅 읽기", Promise.all([getDoc(doc(B, "teams/T")), getDoc(doc(B, "teams/T/tasks/shared1")), getDocs(collection(B, "teams/T/messages"))]).then((r) => r.forEach(assertSucceeds)));
await t("B가 내 정보 읽기", assertSucceeds(getDoc(doc(B, "users/B"))));
await t("B가 일정 등록", assertSucceeds(setDoc(doc(B, "teams/T/tasks/b-1"), { title: "B 일정", createdBy: "B", shared: false })));
await t("B가 공지에 내 완료 체크", assertSucceeds(updateDoc(doc(B, "teams/T/tasks/shared1"), { "doneBy.B": 5 })));
await t("B가 채팅 보내기", assertSucceeds(addDoc(collection(B, "teams/T/messages"), { uid: "B", text: "hi", sentAt: 2 })));
await t("B가 우리 저장소 파일 보내기", assertSucceeds(addDoc(collection(B, "teams/T/messages"), { uid: "B", text: "", sentAt: 3, fileUrl: "https://hmsgclgjmbtwsuruqakt.supabase.co/storage/v1/object/public/team-files/T/x.png" })));
await t("B가 내 이름·직책 고치기", assertSucceeds(setDoc(doc(B, "teams/T/members/B"), { name: "비비", title: "발표" }, { merge: true })));
await t("X가 코드로 그룹 찾기", assertSucceeds(getDoc(doc(X, "codes/ABC234"))));
await t("X가 맞는 코드로 참여", assertSucceeds(setDoc(doc(X, "teams/T/members/X"), { name: "엑스", title: "", joinCode: "ABC234", shown: true })));
await t("참여 뒤 X가 그룹 읽기", assertSucceeds(getDoc(doc(X, "teams/T"))));
await t("X가 나가기", assertSucceeds(deleteDoc(doc(X, "teams/T/members/X"))));
await t("A가 새 그룹 만들기 (팀 → 멤버 → 코드)", (async () => {
  await assertSucceeds(setDoc(doc(A, "teams/N1"), { name: "새", code: "NEW234", ownerUid: "A" }));
  await assertSucceeds(setDoc(doc(A, "teams/N1/members/A"), { name: "리더", title: "", shown: true }));
  await assertSucceeds(setDoc(doc(A, "codes/NEW234"), { teamId: "N1" }));
})());
await t("A가 내 메시지 수정", assertSucceeds(updateDoc(doc(A, "teams/T/messages/m1"), { text: "안녕하세요", editedAt: 9 })));
await t("A가 내 메시지 삭제(내용 비우기)", assertSucceeds(updateDoc(doc(A, "teams/T/messages/m1"), { text: "", deleted: true })));
await t("B가 내 첨부 메시지 삭제", (async () => {
  const r = await addDoc(collection(B, "teams/T/messages"), { uid: "B", text: "", sentAt: 6, fileUrl: "https://hmsgclgjmbtwsuruqakt.supabase.co/storage/v1/object/public/team-files/T/y.png", fileName: "y.png" });
  const { deleteField } = await import("firebase/firestore");
  await assertSucceeds(updateDoc(r, { text: "", deleted: true, fileUrl: deleteField(), fileName: deleteField() }));
})());
await t("A(리더)가 공지 고치기", assertSucceeds(updateDoc(doc(A, "teams/T/tasks/shared1"), { title: "공지2" })));

console.log("공격 시도 (모두 막혀야 함)");
await t("X(외부인)가 그룹 읽기", assertFails(getDoc(doc(X, "teams/T"))));
await t("X가 공지·채팅 읽기", Promise.all([assertFails(getDoc(doc(X, "teams/T/tasks/shared1"))), assertFails(getDocs(collection(X, "teams/T/messages")))]));
await t("X가 내 정보에 남의 그룹 넣고 채팅 읽기", (async () => {
  await setDoc(doc(X, "users/X"), { name: "엑스", teamId: "T", role: "member", teamIds: ["T"] });
  await assertFails(getDocs(collection(X, "teams/T/messages")));
})());
await t("X가 틀린 코드로 참여", assertFails(setDoc(doc(X, "teams/T/members/X"), { name: "엑스", joinCode: "ZZZ999" })));
await t("X가 코드 없이 참여", assertFails(setDoc(doc(X, "teams/T/members/X"), { name: "엑스" })));
await t("X가 그룹 목록 훑기", assertFails(getDocs(collection(X, "teams"))));
await t("X가 초대 코드 목록 훑기", assertFails(getDocs(collection(X, "codes"))));
await t("X가 코드 필드로 그룹 찾기 (예전 방식)", assertFails(getDocs(query(collection(X, "teams"), where("code", "==", "ABC234")))));
await t("X가 남의 회원 정보(이메일) 읽기", assertFails(getDoc(doc(X, "users/A"))));
await t("B가 다른 멤버 회원 정보 읽기", assertFails(getDoc(doc(B, "users/A"))));
await t("X가 회원 목록 훑기", assertFails(getDocs(collection(X, "users"))));
await t("B가 남의 개인 일정 읽기", assertFails(getDoc(doc(B, "teams/T/tasks/privA"))));
await t("B가 남의 완료 체크 바꾸기", assertFails(updateDoc(doc(B, "teams/T/tasks/shared1"), { "doneBy.A": 9 })));
await t("B가 따옴표 든 이상한 ID로 일정 만들기", assertFails(setDoc(doc(B, 'teams/T/tasks/x" onmouseover="alert(1)'), { title: "t", createdBy: "B" })));
await t("B가 다른 주소를 파일로 보내기", assertFails(addDoc(collection(B, "teams/T/messages"), { uid: "B", sentAt: 4, fileUrl: "javascript:alert(1)" })));
await t("B가 남의 이름으로 채팅", assertFails(addDoc(collection(B, "teams/T/messages"), { uid: "A", text: "가짜", sentAt: 5 })));
await t("B가 남의 멤버 정보 고치기", assertFails(setDoc(doc(B, "teams/T/members/A"), { name: "해킹" }, { merge: true })));
await t("B가 남의 그룹 코드 문서 만들기", assertFails(setDoc(doc(B, "codes/QQQ234"), { teamId: "T" })));
await t("B가 그룹 리더 바꾸기", assertFails(updateDoc(doc(B, "teams/T"), { ownerUid: "B" })));
await t("B가 내 정보에 리더 역할 넣기", assertFails(setDoc(doc(B, "users/B"), { role: "owner", teamId: "T" }, { merge: true })));
await t("B가 요금제 Pro로 바꾸기", assertFails(setDoc(doc(B, "plans/B"), { tier: "pro" })));
await t("B가 남의 메시지 수정", assertFails(updateDoc(doc(B, "teams/T/messages/m2"), { text: "해킹" })));
await t("B가 남의 메시지 삭제", assertFails(updateDoc(doc(B, "teams/T/messages/m2"), { text: "", deleted: true })));
await t("삭제된 메시지 되살리기", assertFails(updateDoc(doc(A, "teams/T/messages/m1"), { text: "되살리기", deleted: false })));
await t("B가 내 메시지 보낸 사람 바꾸기", (async () => {
  const r = await addDoc(collection(B, "teams/T/messages"), { uid: "B", text: "원래", sentAt: 7 });
  await assertFails(updateDoc(r, { uid: "A" }));
  await assertFails(updateDoc(r, { sentAt: 99999 }));
  await assertFails(updateDoc(r, { fileUrl: "javascript:alert(1)" }));
})());
await t("메시지 완전 삭제(문서 지우기)는 막힘", assertFails(deleteDoc(doc(A, "teams/T/messages/m1"))));
await t("로그인 안 한 사람이 코드 읽기", assertFails(getDoc(doc(anon, "codes/ABC234"))));
await t("나간 X가 다시 채팅 읽기", assertFails(getDocs(collection(X, "teams/T/messages"))));

const rep = (who, extra = {}) => ({ reporterUid: who, teamId: "T", messageId: "m2", targetUid: "A", reason: "스팸·광고", text: "내용", fileUrl: "", at: 1, ...extra });
await t("B가 메시지 신고", assertSucceeds(addDoc(collection(B, "reports"), rep("B"))));
await t("B가 남의 이름으로 신고", assertFails(addDoc(collection(B, "reports"), rep("A"))));
await t("X(외부인)가 그룹 메시지 신고", assertFails(addDoc(collection(X, "reports"), rep("X"))));
await t("B가 없는 사유로 신고", assertFails(addDoc(collection(B, "reports"), rep("B", { reason: "아무거나" }))));
await t("B가 이상한 필드 넣어 신고", assertFails(addDoc(collection(B, "reports"), rep("B", { admin: true }))));
await t("신고 목록 읽기는 아무도 못 함", Promise.all([assertFails(getDocs(collection(A, "reports"))), assertFails(getDocs(collection(B, "reports")))]));

console.log(`\n결과: 통과 ${pass} / 실패 ${fail}`);
await env.cleanup();
process.exit(fail ? 1 : 0);
