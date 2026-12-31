# MediaPipe poses from forehand topspin videos (2026-12-31)

53 YouTube videos, 6.4 h, 792737 frames. One gzipped pose JSON (schema v2, COCO-17) per video: `<YouTube id>_poses_mediapipe_lite.json.gz`.

- Model: `pose_landmarker_lite.task`, the same mapping as `scripts/poses/export_poses_mediapipe.py`.
- Sampling: one step per native video frame. Unzip with `gunzip -k <file>`.
- **Whole lessons, not cut into strokes.** They contain talking, close-ups, cuts, demonstrations of mistakes and other strokes. Only one person per frame, not necessarily the player. Check a clip before using it for a norm.
- Choice: found by search in many languages; checked by eye on 8 frames per video for being table tennis and about the forehand topspin. Not watched in full.
- "Side-ish" is a rough estimate: share of confident pose frames where shoulder width is under 0.45 of torso length. It counts talking frames too and is not the app's camera-angle estimator.
- The videos belong to their authors and are not stored here. Ask the authors before using their lessons in a release.

| Video | Title | Seconds | intervalMs | Frames | With pose | Side-ish | Note |
|---|---|---|---|---|---|---|---|
| [-KqSH_FC6o8](https://www.youtube.com/watch?v=-KqSH_FC6o8) | 【卓球ドライブ】初心者でも無理なく入る！フォアドライブ打ち方の基本を完全解説 | 823 | 33 | 24952 | 79% | 46% |  |
| [1Gu67snUBds](https://www.youtube.com/watch?v=1Gu67snUBds) | (Slow-motion video of horizontal angle) How national players hit forehands | 271 | 17 | 15969 | 100% | 51% | side view, normal and slow motion, several players |
| [2WWpJEdhO9U](https://www.youtube.com/watch?v=2WWpJEdhO9U) | Why your Forehand Loop Fails ------- Fix These 4 Mistakes | 511 | 33 | 15482 | 89% | 22% |  |
| [6oyyDYgQZbU](https://www.youtube.com/watch?v=6oyyDYgQZbU) | 正手拉下旋3 脚下要点#乒乓球 #乒乓球教学 #正手拉下旋 | 185 | 33 | 5616 | 96% | 33% |  |
| [B4a4tnWXT3I](https://www.youtube.com/watch?v=B4a4tnWXT3I) | 房教练教你正手拉下旋！引拍方向决定弧线！ | 388 | 33 | 11743 | 98% | 20% |  |
| [CQXOd6fdPzU](https://www.youtube.com/watch?v=CQXOd6fdPzU) | Bài hướng dẫn kĩ thuật số 2 : Cách giật 4 trường hợp của quả giật phải xoáy xuống | 627 | 33 | 18999 | 100% | 67% |  |
| [D6Si-4irRic](https://www.youtube.com/watch?v=D6Si-4irRic) | (Eng Sub) Zhang Jike-Learning how to play a Forehand topspin (Against back spin) | 333 | 40 | 8321 | 85% | 57% |  |
| [DJ5zeyvfkeg](https://www.youtube.com/watch?v=DJ5zeyvfkeg) | Ma Long topspin training footage (great angle and slowmo) | 134 | 20 | 6722 | 92% | 44% | training footage, slow motion, player small in frame |
| [DoAQA3JgaXQ](https://www.youtube.com/watch?v=DoAQA3JgaXQ) | How To Play Table Tennis - Forehand Topspin | 208 | 40 | 5204 | 77% | 30% | shows a left-handed variant |
| [GtRtZ0EVLTY](https://www.youtube.com/watch?v=GtRtZ0EVLTY) | 《乒乓球慢动作教学视频》第481集：吴迪正手拉球慢动作 | 466 | 33 | 14116 | 94% | 44% |  |
| [I99BjizeWeE](https://www.youtube.com/watch?v=I99BjizeWeE) | 💪Forehand Loop for Beginners – Basic Technique & Feel | 668 | 33 | 20227 | 99% | 64% |  |
| [IMqqarIigFc](https://www.youtube.com/watch?v=IMqqarIigFc) | COMMENT FAIRE UN TOPSPIN COUP-DROIT SUR BALLE COUPÉE (5 étapes)/ Tennis de Table | 667 | 33 | 20211 | 97% | 21% |  |
| [J01CIoqvH2s](https://www.youtube.com/watch?v=J01CIoqvH2s) | (Table Tennis Drive Masterclass) How to Master the Forehand Drive | 387 | 33 | 11721 | 80% | 39% |  |
| [J4ZTcPlOmto](https://www.youtube.com/watch?v=J4ZTcPlOmto) | Slow-motion of Forehand Loops VS Backspin | 417 | 33 | 12630 | 98% | 26% |  |
| [JxnwSe42WeY](https://www.youtube.com/watch?v=JxnwSe42WeY) | Table Tennis Forehand Topspin: Why Trying to Hit Harder Doesn't Work | 713 | 17 | 41958 | 97% | 82% |  |
| [KOlBsGvEsCk](https://www.youtube.com/watch?v=KOlBsGvEsCk) | Is the Forehand Drive Everything in Table Tennis? / Learning the Forehand Drive from Scratch | 626 | 33 | 18973 | 98% | 59% |  |
| [Lk2wr5R5jQo](https://www.youtube.com/watch?v=Lk2wr5R5jQo) | Forehand Topspin technique of the Chinese National table tennis Team | 270 | 33 | 8172 | 98% | 26% |  |
| [MbztXL8s_7g](https://www.youtube.com/watch?v=MbztXL8s_7g) | TABLE TENNIS TUTORIAL 🏓 / FOREHAND TOPSPIN | 144 | 33 | 4363 | 99% | 68% |  |
| [N5Wf8YEa7dA](https://www.youtube.com/watch?v=N5Wf8YEa7dA) | 【卓球】フォアドライブの基本。フォアドライブ、上から見るか？横から見るか？ | 85 | 33 | 2583 | 85% | 29% |  |
| [PSSllfDg5qI](https://www.youtube.com/watch?v=PSSllfDg5qI) | Table Tennis Tutorial / How to play table tennis - Forehand Topspin / Hoang Chop Bong Ban | 899 | 17 | 52855 | 99% | 21% |  |
| [QIxLCvkzAUs](https://www.youtube.com/watch?v=QIxLCvkzAUs) | FOREHAND TOPSPIN in TABLE TENNIS (3 quick tips for forehand topspin technique) | 395 | 33 | 11970 | 97% | 9% |  |
| [SrtiNU4nq9Y](https://www.youtube.com/watch?v=SrtiNU4nq9Y) | Trénujte jako Petr Korbel - Topspin | 598 | 40 | 14962 | 81% | 43% |  |
| [SuHCQLyoaQ8](https://www.youtube.com/watch?v=SuHCQLyoaQ8) | Table Tennis Teaching and Training Forehand Forward Loop Ball Playing Method Loop Ball TechniqueEP26 | 417 | 40 | 10436 | 92% | 42% |  |
| [UefkiSPaj2Y](https://www.youtube.com/watch?v=UefkiSPaj2Y) | Kai Zhang Slow-Motion Forehand Loop | 27 | 33 | 809 | 100% | 34% | short slow-motion clip |
| [V-fLySZIoOg](https://www.youtube.com/watch?v=V-fLySZIoOg) | (#EBS Lifelong School) The Basics of the 4-Spin: Forehand Loop Topspin│Kim Jeong-hoon's Learn and... | 816 | 33 | 24724 | 97% | 12% |  |
| [VIpekoYiPys](https://www.youtube.com/watch?v=VIpekoYiPys) | 《乒乓球慢动作教学视频》第62集：薛飞直拍正手拉球左侧面超级慢镜头 | 181 | 33 | 5487 | 88% | 66% | side view, slow motion, penhold grip |
| [XcS7ol2GP10](https://www.youtube.com/watch?v=XcS7ol2GP10) | Super reliable forehand loop technique | 387 | 40 | 9686 | 95% | 45% |  |
| [_MXx24L6_9k](https://www.youtube.com/watch?v=_MXx24L6_9k) | Forehand Topspin: The Basics Everyone Should Know | 527 | 33 | 15981 | 87% | 26% |  |
| [_qb1Ju1uMlE](https://www.youtube.com/watch?v=_qb1Ju1uMlE) | ТОПСПІН СПРАВА: ключові помилки, які гальмують твій прогрес | 329 | 17 | 19378 | 100% | 27% |  |
| [dmwHdXipvkQ](https://www.youtube.com/watch?v=dmwHdXipvkQ) | ［桌球教學］兩分鐘教會你 國手級正手下旋拉feat.羅聿凱 | 147 | 17 | 8670 | 96% | 25% |  |
| [esDSbj1oIFU](https://www.youtube.com/watch?v=esDSbj1oIFU) | Forehand Topspin. Part 1 - RFETM Training Space Ep. 3 | 451 | 40 | 11274 | 91% | 21% |  |
| [etwDRKV7U10](https://www.youtube.com/watch?v=etwDRKV7U10) | Your First Forehand Topspin / Table Tennis Beginner Tutorial | 497 | 33 | 15066 | 93% | 14% |  |
| [fFvAv0BC1v4](https://www.youtube.com/watch?v=fFvAv0BC1v4) | How to learn PERFECT Forehand Loop / MLFM Table Tennis Tutorial | 702 | 17 | 41285 | 82% | 39% |  |
| [fYIUoU-FhkI](https://www.youtube.com/watch?v=fYIUoU-FhkI) | Forehand topspin - beginner to advanced in 5 stages | 610 | 40 | 15240 | 94% | 25% |  |
| [gww_YdavlUI](https://www.youtube.com/watch?v=gww_YdavlUI) | Forehand Topspin Technique | 804 | 40 | 20107 | 92% | 22% | compares drive with topspin |
| [h9Zo_V5T4Qc](https://www.youtube.com/watch?v=h9Zo_V5T4Qc) | Фанг Бо, рассказывает, как делать топспин справа. | 433 | 33 | 13108 | 80% | 35% |  |
| [jOpHKDKk91w](https://www.youtube.com/watch?v=jOpHKDKk91w) | Ma Long Loop Slow Motion 2019 | 302 | 40 | 7550 | 89% | 38% | match footage, other strokes mixed in |
| [kEfMku8rBI8](https://www.youtube.com/watch?v=kEfMku8rBI8) | फोरहैंड टॉपस्पिन टेबल टेनिस ट्यूटोरियल – शौकिया खिलाड़ियों के लिए आवश्यक टिप्स | 569 | 33 | 17247 | 100% | 3% |  |
| [luSabdHsBHs](https://www.youtube.com/watch?v=luSabdHsBHs) | 【3分でわかる・初心者編】勝てるフォアドライブのコツ【勝てる卓球 #1】 | 237 | 33 | 7175 | 92% | 22% |  |
| [m1oTd8MN-Ws](https://www.youtube.com/watch?v=m1oTd8MN-Ws) | 用慢动作教你！正手拉球！值得收藏！Teach you in slow motion! Forehand pull! Worth collecting! | 192 | 33 | 5809 | 99% | 1% | presenter in front of inset footage; the pose is likely the presenter |
| [mGBYUkTIT1E](https://www.youtube.com/watch?v=mGBYUkTIT1E) | どんなブチ切れも一撃！下回転を強打するためのインパクトの方法とは！？ | 675 | 33 | 20452 | 95% | 31% |  |
| [qYJrU6icmAU](https://www.youtube.com/watch?v=qYJrU6icmAU) | שלטו בסיבוב טופספין של פורהנד נגד חסימה | 319 | 20 | 15944 | 87% | 9% |  |
| [rHLzQB-ICaw](https://www.youtube.com/watch?v=rHLzQB-ICaw) | Improved the power of Forehand Topspin against Backspin (high level) | 412 | 33 | 12485 | 91% | 34% |  |
| [rWLPIFzyVkE](https://www.youtube.com/watch?v=rWLPIFzyVkE) | Держи локоть! Топ-спин справа. #tabletennis #настольныйтеннис #рекомендации | 568 | 17 | 33424 | 93% | 44% |  |
| [s3Q9-HnAq6o](https://www.youtube.com/watch?v=s3Q9-HnAq6o) | Topspin forehand in ping-pong / A shot to master! | 445 | 33 | 13478 | 77% | 32% |  |
| [sV3XBi7eRAU](https://www.youtube.com/watch?v=sV3XBi7eRAU) | How to improve your forehand | 151 | 33 | 4571 | 95% | 28% |  |
| [szQeTZKtDZU](https://www.youtube.com/watch?v=szQeTZKtDZU) | 如何拉出高质量的正手弧圈球，王教练来教你绝对干货, How to execute high-quality forehand topspin shots, | 626 | 33 | 18969 | 88% | 28% |  |
| [ucz6vCbDRvw](https://www.youtube.com/watch?v=ucz6vCbDRvw) | Comment faire un top coup droit, avec Joé Seyfried / Tennis de Table | 135 | 40 | 3372 | 88% | 41% |  |
| [usswCKeM77A](https://www.youtube.com/watch?v=usswCKeM77A) | (#EBSLifelongSchool) Challenge the Quarterfinals! Forehand Topspin / Kim Jung-hoon’s Table Tennis... | 789 | 33 | 23897 | 98% | 10% |  |
| [vEHmDdN4d8c](https://www.youtube.com/watch?v=vEHmDdN4d8c) | Forehand Topspin Against Backspin / Table Tennis Tutorial | 276 | 20 | 13777 | 96% | 12% |  |
| [vmiCgnS1QyA](https://www.youtube.com/watch?v=vmiCgnS1QyA) | Comparison of Fan Zhendong and Zhang Jike's Forehand and Backhand Loops Against Topspin and Backspin | 234 | 33 | 7091 | 91% | 34% | backhand loops mixed in, split screen |
| [woT6NgJymBk](https://www.youtube.com/watch?v=woT6NgJymBk) | Der Vorhand-Topspin I Technikleitbilder der Deutschen Tischtennis-Akademie | 58 | 40 | 1438 | 93% | 19% |  |
| [xo9M8v9k564](https://www.youtube.com/watch?v=xo9M8v9k564) | Stop Rolling Your Wrist! 2 Secrets to a Deadly Forehand Loop That Amateurs Always Miss | 893 | 33 | 27058 | 98% | 50% |  |
