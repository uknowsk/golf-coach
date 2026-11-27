# ⛳ 나만의 골프강사 (Golf Coach)

갤러리에서 스윙 영상을 고르면 휴대폰 안에서(인터넷 없이) AI가 자세를 분석해요.

- 스윙 분석: 머리 움직임, 스웨이 / 얼리 익스텐션, 캐스팅, 스윙 궤도 → 점수 + 팁
- 영상 위에 뼈대, 머리 기준 원, 손 궤적(파랑=백스윙, 주황=다운스윙) 표시
- 공 궤적 그리기: 자동 추적 또는 3번 터치로 직접 그리기

## 설치
[Releases → latest](../../releases/tag/latest) 에서 `GolfCoach.apk` 를 휴대폰으로 받아 설치하세요.

## 개발
Kotlin + MediaPipe Pose Landmarker. `main` 에 push 하면 GitHub Actions가 APK를 빌드해요.
