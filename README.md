<div align="center">

<img src="frontend/public/brand/logo-light.png" width="88" alt="" />
<br /><br />
<picture>
  <source media="(prefers-color-scheme: dark)" srcset=".github/readme/wordmark-dark.svg" />
  <img src=".github/readme/wordmark-light.svg" height="40" alt="ANSWERFIT" />
</picture>

**카메라를 켜고 말로 답하는 AI 모의 면접 코칭 플랫폼**

[![CI/CD](https://github.com/likelion-backendschool-9th/answerfit/actions/workflows/deploy.yml/badge.svg?branch=develop)](https://github.com/likelion-backendschool-9th/answerfit/actions/workflows/deploy.yml)
![Next.js](https://img.shields.io/badge/Next.js-16-000000?logo=nextdotjs&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring_Boot-4.2-6DB33F?logo=springboot&logoColor=white)
![FastAPI](https://img.shields.io/badge/FastAPI-Python_3.12-009688?logo=fastapi&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-17-4169E1?logo=postgresql&logoColor=white)

</div>

<img src=".github/readme/home.png" alt="ANSWERFIT 홈 화면" />

## 소개

질문 목록을 눈으로 읽는 연습이 아니라, **면접관의 질문을 듣고 소리 내어 답하는 실전형 연습**을 제공합니다.
자기소개서·직무기술서와 CS 문제 은행으로 AI가 질문하고, 답변이 끝나면 **답변 내용과 전달력(시선, 답변 시간)** 을 함께 피드백합니다.

## 주요 기능

<img src=".github/readme/interview.gif" alt="질문 듣기, 힌트 보기, 답변 녹음, 분석까지 이어지는 면접 진행 화면" />

| 기능 | 설명 |
| --- | --- |
| **4가지 면접 유형** | 경험(자소서·직무기술서 기반 심층 질문), CS, 인성·컬처핏, PT(이슈 기사 → 준비 → 발표 → 질의응답) |
| **연습 / 실전 모드** | 연습은 시간 제한 없이 힌트를 보며, 실전은 답변 시간 제한과 유형 묶기(최대 3개)로 진행 |
| **꼬리 질문** | 핵심 키워드가 빠졌거나 점수가 낮은 답변에 AI가 이어서 질문 |
| **음성 면접** | 질문은 TTS로 읽어 주고, 답변은 녹음해 STT로 받아 적음 |
| **시선 분석** | 브라우저에서 MediaPipe로 정면 응시 비율을 재고, 서버에는 점수만 보냄 |
| **AI 피드백 리포트** | 질문별 총평·핵심 키워드 체크·심화 학습 키워드·면접관 팁, 녹화 영상, PDF 저장 |
| **질문 아카이브** | 카테고리별 CS·인성 질문과 모범답안. 사용자가 올린 질문은 관리자 승인 뒤 반영 |
| **마이페이지** | 이번 달 응시·평균 점수, 유형·CS 카테고리별 점수(지난달 비교), 면접 기록과 서류 관리 |

## 화면

| 면접 준비 | 결과 요약 |
| :---: | :---: |
| <img src=".github/readme/setup.png" alt="면접 준비 화면" /> | <img src=".github/readme/result.png" alt="면접 결과 요약 화면" /> |
| **질문별 AI 피드백** | **마이페이지 대시보드** |
| <img src=".github/readme/feedback.png" alt="질문별 AI 피드백 화면" /> | <img src=".github/readme/dashboard.png" alt="마이페이지 대시보드 화면" /> |

## 아키텍처

```mermaid
flowchart LR
    U["브라우저<br/>MediaPipe 시선 분석"] --> N[Nginx]
    N --> F["frontend<br/>Next.js"]
    F --> B["backend<br/>Spring Boot"]
    B --> DB[(PostgreSQL)]
    B --> V[("업로드 볼륨<br/>서류·녹화 영상")]
    B -- 내부 토큰 --> A["ai-server<br/>FastAPI"]
    A --> L["LLM<br/>Anthropic · OpenAI"]
    A --> S["STT · TTS<br/>Groq Whisper · Edge TTS"]
```

| 경로 | 역할 |
| --- | --- |
| [`frontend/`](frontend) | 화면과 BFF. 모든 요청을 받아 백엔드를 호출 |
| [`backend/`](backend) | 회원·면접·질문·평가 등 도메인 API와 저장 |
| [`ai-server/`](ai-server) | 질문 생성·답변 평가·임베딩·음성 처리. 백엔드만 호출하고 DB에 붙지 않음 |
| [`nginx/`](nginx), [`deploy/`](deploy), [`compose.prod.yaml`](compose.prod.yaml) | 운영 배포 구성 |

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| Frontend | Next.js 16 (App Router), React 19, TypeScript, CSS Modules, MediaPipe Tasks Vision |
| Backend | Java 21, Spring Boot 4.2, Spring Data JPA, Spring Security (OAuth2 Resource Server), PostgreSQL 17 |
| AI | Python 3.12, FastAPI, Anthropic·OpenAI API, OpenAI Embedding, Groq Whisper(STT), Edge TTS |
| Infra | Docker Compose, Nginx, GitHub Actions, GHCR |

## 빠르게 실행

프론트엔드만으로 **목업 데이터 모드**에서 모든 화면을 볼 수 있습니다. 백엔드와 API 키가 필요 없습니다.

```bash
cd frontend
npm install
npm run dev   # http://localhost:3000
```

푸터의 전환기에서 역할(비회원·회원·관리자)과 데이터 모드(목업·실제 API)를 바꿀 수 있습니다.
실제 API로 실행하려면 각 모듈 문서를 따릅니다: [frontend](frontend/README.md) · [ai-server](ai-server/README.md) · [운영 배포](docs/deployment.md)

## 문서

- [협업 규칙](CONTRIBUTING.md): 브랜치, 커밋, PR
- [문서 규칙](docs/README.md): 기능별 계획·결정 문서 위치
- [평가 기준](docs/backend/evaluation/README.md) · [테스트 규칙](docs/testing.md) · [API 응답 형식](docs/api-response.md)

## 팀

| <img src="https://github.com/Dev-JihyeMoon.png" width="88" /> | <img src="https://github.com/jh09-13.png" width="88" /> | <img src="https://github.com/gihyeonBae.png" width="88" /> | <img src="https://github.com/hdown1241-commits.png" width="88" /> |
| :---: | :---: | :---: | :---: |
| 문지혜 | 박준하 | 배기현 | 임재현 |
| [@Dev-JihyeMoon](https://github.com/Dev-JihyeMoon) | [@jh09-13](https://github.com/jh09-13) | [@gihyeonBae](https://github.com/gihyeonBae) | [@hdown1241-commits](https://github.com/hdown1241-commits) |
