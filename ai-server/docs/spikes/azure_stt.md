# Azure STT 스파이크

상태: **미실행** (Azure Speech 키 없음). 아래는 프론트 코드와 Azure 공식 문서로만 확인한 내용이다.

## 프론트 녹음 형식

`frontend/features/interview/useRecorder.ts`, `useCamera.ts` 기준.

- `getUserMedia({ video: 1280x720, audio: true })` 스트림을 그대로 녹화한다. 결과는 음성이 아니라 **영상 파일**이다.
- `new MediaRecorder(stream)`에 `mimeType`과 비트레이트를 지정하지 않는다. 컨테이너와 코덱은 브라우저가 정한다.
- 따라서 계획서의 `contentType: "audio/webm"`(`01_common` 11-1)과 다르다.

## 문서로 확인한 것 (2026-12-01)

| 항목 | 빠른 전사 REST (`api-version=2025-10-15`) |
| --- | --- |
| 파일 한도 | 5시간 미만, 500MB 미만 |
| 형식 | WAV, MP3, OPUS/OGG, FLAC, WMA, AAC, ALAW·MULAW(WAV), AMR, WebM, SPEEX |
| MP4 | 지원 목록에 없음 |
| 영상 트랙이 든 WebM | 문서에 명시 없음 |
| 구문 목록 | 지원 (`phraseList.phrases`) |
| `ko-KR` | 지원 |
| 처리 시간 | "실시간보다 빠름"이라고만 적혀 있고 수치 없음 |

출처: [빠른 전사](https://learn.microsoft.com/en-us/azure/ai-services/speech-service/fast-transcription-create), [지원 형식](https://learn.microsoft.com/en-us/azure/ai-services/speech-service/batch-transcription-audio-data)

## 걸리는 점

- `audio_fetcher`의 25MB 한도는 720p 영상에는 작을 수 있다. 예를 들어 2.5Mbps라면 25MB는 약 80초다. 실제 비트레이트는 재 보지 않았다.
- MP4로 녹화하는 브라우저는 변환 없이 받지 못할 수 있다.

## 키를 받으면 확인할 것

1. Chrome·Safari 녹화 파일을 그대로 보냈을 때 전사되는지
2. 구문 목록을 넣었을 때와 뺐을 때의 CS 용어 인식 차이
3. 1분·2분·5분 답변의 처리 시간 (턴 예산 p95 3초, 타임아웃 10초)
4. 답변 길이별 파일 크기
5. 1이 안 되면 ffmpeg로 음성만 16kHz mono WAV로 변환해 재시도
