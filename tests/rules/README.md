# Firestore 규칙 시험

`npm install` 후 이 폴더에서:

```powershell
copy ..\..\firestore.rules .
npx firebase-tools@13 emulators:exec --only firestore --project moa-rules-test "node test.mjs"
```

정상 사용(만들기·참여·나가기·일정·채팅)은 통과하고, 남의 그룹·회원 정보 읽기, 틀린 코드 참여, 이상한 ID·주소 등 공격은 모두 막혀야 합니다.
