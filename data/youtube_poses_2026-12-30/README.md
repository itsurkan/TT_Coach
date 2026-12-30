# MediaPipe poses from YouTube lessons (2026-12-30)

41 of 58 requested videos. One gzipped pose JSON (schema v2, COCO-17) per video: `<YouTube id>_poses_mediapipe_lite.json.gz`.

- Model: `pose_landmarker_lite.task`, the same mapping as `scripts/poses/export_poses_mediapipe.py`.
- Sampling: one step per native video frame (`intervalMs` = round(1000 / fps)).
- Only one person per frame. Lessons contain cuts, close-ups and several people, so check a clip before using it.
- Unzip with `gunzip -k <file>`.

| Video | Seconds | intervalMs | Frames | Frames with pose |
|---|---|---|---|---|
| [4quCljrVgN8](https://www.youtube.com/watch?v=4quCljrVgN8) | 310 | 17 | 18231 | 82% |
| [5PZpOOeASzM](https://www.youtube.com/watch?v=5PZpOOeASzM) | 395 | 40 | 9876 | 86% |
| [7gxVpFSQjys](https://www.youtube.com/watch?v=7gxVpFSQjys) | 237 | 17 | 13920 | 93% |
| [BfFRmiXlBGg](https://www.youtube.com/watch?v=BfFRmiXlBGg) | 90 | 40 | 2250 | 49% |
| [C44JM0BJI5U](https://www.youtube.com/watch?v=C44JM0BJI5U) | 251 | 40 | 6282 | 88% |
| [CO4pOjLLEZ4](https://www.youtube.com/watch?v=CO4pOjLLEZ4) | 62 | 40 | 1539 | 100% |
| [CZn2fTMepok](https://www.youtube.com/watch?v=CZn2fTMepok) | 701 | 17 | 41248 | 89% |
| [EmYKJLEgSxE](https://www.youtube.com/watch?v=EmYKJLEgSxE) | 164 | 40 | 4096 | 87% |
| [EqACP6NqfLA](https://www.youtube.com/watch?v=EqACP6NqfLA) | 256 | 33 | 7760 | 81% |
| [FI-EbgfFdq4](https://www.youtube.com/watch?v=FI-EbgfFdq4) | 141 | 40 | 3532 | 91% |
| [GE5fJmiCJ8w](https://www.youtube.com/watch?v=GE5fJmiCJ8w) | 190 | 33 | 5745 | 100% |
| [GLDK9kKicGc](https://www.youtube.com/watch?v=GLDK9kKicGc) | 196 | 17 | 11505 | 73% |
| [GUm9rq74sFE](https://www.youtube.com/watch?v=GUm9rq74sFE) | 570 | 40 | 14248 | 85% |
| [GxAqmTLZLh0](https://www.youtube.com/watch?v=GxAqmTLZLh0) | 230 | 20 | 11518 | 94% |
| [J4mwDbXBaTg](https://www.youtube.com/watch?v=J4mwDbXBaTg) | 512 | 17 | 30127 | 98% |
| [KcmDLYKHx0M](https://www.youtube.com/watch?v=KcmDLYKHx0M) | 217 | 33 | 6566 | 92% |
| [Kj_fK8BFTvE](https://www.youtube.com/watch?v=Kj_fK8BFTvE) | 179 | 40 | 4476 | 79% |
| [LeTQf7oD11k](https://www.youtube.com/watch?v=LeTQf7oD11k) | 1095 | 33 | 33176 | 99% |
| [MnpkPbACZoM](https://www.youtube.com/watch?v=MnpkPbACZoM) | 1421 | 42 | 33840 | 94% |
| [OJ37QHHBgvs](https://www.youtube.com/watch?v=OJ37QHHBgvs) | 613 | 17 | 36054 | 99% |
| [Q8wQ4nRIgog](https://www.youtube.com/watch?v=Q8wQ4nRIgog) | 534 | 17 | 31430 | 98% |
| [QHh2eVhFukc](https://www.youtube.com/watch?v=QHh2eVhFukc) | 258 | 33 | 7825 | 91% |
| [R7V2WmvZsp4](https://www.youtube.com/watch?v=R7V2WmvZsp4) | 10 | 33 | 310 | 100% |
| [Vrg3T12vHyM](https://www.youtube.com/watch?v=Vrg3T12vHyM) | 787 | 42 | 18745 | 98% |
| [W1GEi84GG_Q](https://www.youtube.com/watch?v=W1GEi84GG_Q) | 148 | 33 | 4481 | 83% |
| [Z8UTWUTVI5Y](https://www.youtube.com/watch?v=Z8UTWUTVI5Y) | 69 | 33 | 2080 | 83% |
| [ZGdn2FKzwtI](https://www.youtube.com/watch?v=ZGdn2FKzwtI) | 191 | 40 | 4780 | 18% |
| [ZjaDBk9CKbU](https://www.youtube.com/watch?v=ZjaDBk9CKbU) | 343 | 33 | 10390 | 53% |
| [_D0FurWO_l0](https://www.youtube.com/watch?v=_D0FurWO_l0) | 241 | 42 | 5729 | 90% |
| [aOu-boRENUA](https://www.youtube.com/watch?v=aOu-boRENUA) | 122 | 33 | 3694 | 66% |
| [b3GDC8N7GUk](https://www.youtube.com/watch?v=b3GDC8N7GUk) | 825 | 17 | 48555 | 98% |
| [cM5xMcwpMp0](https://www.youtube.com/watch?v=cM5xMcwpMp0) | 337 | 33 | 10209 | 98% |
| [cqCPxX4pqaQ](https://www.youtube.com/watch?v=cqCPxX4pqaQ) | 405 | 33 | 12277 | 36% |
| [dCu218PreJo](https://www.youtube.com/watch?v=dCu218PreJo) | 246 | 33 | 7467 | 94% |
| [jlHdkXc-xg8](https://www.youtube.com/watch?v=jlHdkXc-xg8) | 417 | 33 | 12632 | 96% |
| [kPdSpETCono](https://www.youtube.com/watch?v=kPdSpETCono) | 2180 | 33 | 66062 | 87% |
| [lLsepKnpWOE](https://www.youtube.com/watch?v=lLsepKnpWOE) | 464 | 33 | 14059 | 71% |
| [oiMKoak2Wzk](https://www.youtube.com/watch?v=oiMKoak2Wzk) | 438 | 33 | 13264 | 100% |
| [qKITnxcSQ_4](https://www.youtube.com/watch?v=qKITnxcSQ_4) | 338 | 40 | 8442 | 75% |
| [scaXFzNDKcY](https://www.youtube.com/watch?v=scaXFzNDKcY) | 462 | 40 | 11544 | 100% |
| [x-d9FS_3_aE](https://www.youtube.com/watch?v=x-d9FS_3_aE) | 208 | 33 | 6299 | 97% |

## Not downloaded (17)

YouTube asked to confirm "not a bot" for these.

- https://www.youtube.com/watch?v=KtCE7tsg_cM
- https://www.youtube.com/watch?v=ArtMG0UOins
- https://www.youtube.com/watch?v=O9h4FgLcO1Y
- https://www.youtube.com/watch?v=aeuLgL-8x-Q
- https://www.youtube.com/watch?v=OJ5xaWXlahE
- https://www.youtube.com/watch?v=GlZcFR1Cuy8
- https://www.youtube.com/watch?v=sygPnDTcjec
- https://www.youtube.com/watch?v=vQtWCMj-3Ac
- https://www.youtube.com/watch?v=tOEf-noRfiM
- https://www.youtube.com/watch?v=nDeNpl3-QEQ
- https://www.youtube.com/watch?v=-6K88dc-SME
- https://www.youtube.com/watch?v=Lk_KTusbjDk
- https://www.youtube.com/watch?v=EBoCkd3kP6U
- https://www.youtube.com/watch?v=radEGxx3wLE
- https://www.youtube.com/watch?v=f9-pMOdz8M8
- https://www.youtube.com/watch?v=66p72gW_1kc
- https://www.youtube.com/watch?v=0O86ZzeeVzg
