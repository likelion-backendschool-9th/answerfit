package com.likelion.answerfit.interview.adapter.out.persistence;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.document.entity.DocType;
import com.likelion.answerfit.document.entity.Document;
import com.likelion.answerfit.document.entity.DocumentCompetency;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.experience.application.port.in.ExperienceUseCase;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.InterviewView;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.QuestionView;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Setup;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Bank;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.BankCandidate;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PersonalitySetInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PlannedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Competency;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.GeneratedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.QuestionSetInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.SourceDocument;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Turn;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.TurnInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.TurnOutcome;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.ExperienceLine;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.RegisteredExperience;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;
import com.likelion.answerfit.interview.entity.Interview;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.interview.entity.InterviewQuestionSource;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.QuestionSpeech;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.SessionStatus;
import com.likelion.answerfit.question.entity.Question;
import com.likelion.answerfit.question.entity.QuestionKeyword;
import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.question.entity.QuestionStatus;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Repository
public class InterviewProgressPersistence implements InterviewStore {

    private static final String EXPERIENCE_CATEGORY = "경험 면접";

    private final EntityManager em;
    private final TransactionTemplate transaction;
    private final JsonMapper json;

    // 경험 정리는 최근 것부터 이만큼 보낸다.
    private static final int MAX_EXPERIENCES = 10;
    private final ExperienceUseCase experienceUseCase;

    public InterviewProgressPersistence(EntityManager em, PlatformTransactionManager transactions, JsonMapper json,
            ExperienceUseCase experienceUseCase) {
        this.experienceUseCase = experienceUseCase;
        this.em = em;
        this.transaction = new TransactionTemplate(transactions);
        this.json = json;
    }

    @Override
    public long createCs(long memberId, Setup setup) {
        return transaction.execute(status -> {
            List<Long> ids = new ArrayList<>(em.createQuery("""
                    select q.id from Question q where q.major = :major and q.status = :approved and q.deletedAt is null
                    and q.modelAnswer is not null and q.modelAnswer <> ''
                    """, Long.class).setParameter("major", QuestionMajor.CS)
                    .setParameter("approved", QuestionStatus.APPROVED).getResultList());
            // 모범답안이 있어야 답변을 판정할 수 있다.
            if (ids.size() < setup.count()) throw invalid("출제할 수 있는 CS 질문이 부족해요.");
            Collections.shuffle(ids);
            var session = start(memberId, setup, null);
            short seq = 1;
            for (Long id : ids.subList(0, setup.count())) {
                var bank = em.find(Question.class, id);
                em.persist(InterviewQuestion.createFromBank(session, InterviewType.CS, seq++, id, bank.getContent(),
                        bank.getHint()));
            }
            return session.getId();
        });
    }

    @Override
    public QuestionSetInput experienceSource(long memberId, long groupId, Setup setup) {
        return transaction.execute(status -> {
            ownedGroup(memberId, groupId);
            var documents = em.createQuery("""
                    select d from Document d where d.documentGroup.id = :group and d.deletedAt is null
                    and d.extractedText is not null order by d.id
                    """, Document.class).setParameter("group", groupId).getResultList().stream()
                    .filter(document -> !document.getExtractedText().isBlank()).toList();
            if (documents.isEmpty()) throw invalid("서류 분석이 끝난 서류 그룹을 골라 주세요.");
            var competencies = em.createQuery("""
                    select c from DocumentCompetency c where c.document.documentGroup.id = :group
                    and c.document.deletedAt is null and c.document.docType = :jd order by c.document.id, c.sortOrder
                    """, DocumentCompetency.class).setParameter("group", groupId)
                    .setParameter("jd", DocType.JOB_DESCRIPTION).getResultList();
            return new QuestionSetInput(UUID.randomUUID().toString(), setup.company(), setup.count(),
                    documents.stream().map(document -> new SourceDocument(document.getId(), document.getDocType().name(),
                            document.getExtractedText())).toList(),
                    competencies.stream().map(competency -> new Competency(competency.getId(), competency.getName(),
                            competency.getDescription(), competency.getEvidence())).toList(),
                    experiences(memberId));
        });
    }

    /** 경험 정리의 최근 경험(#136). 프롬프트가 너무 길어지지 않게 개수를 줄인다 */
    private List<RegisteredExperience> experiences(long memberId) {
        var all = experienceUseCase.list(memberId);
        return all.subList(Math.max(0, all.size() - MAX_EXPERIENCES), all.size()).reversed().stream()
                .map(experience -> new RegisteredExperience(experience.getId(), experience.getProfile().title(),
                        experience.getProfile().type() == null ? null : experience.getProfile().type().name(),
                        experience.getProfile().organization(), experience.getProfile().role(),
                        experience.getDetails().stream().map(detail -> new ExperienceLine(detail.getKeywords(),
                                detail.getContent(), detail.getPerformance())).toList()))
                .toList();
    }

    @Override
    public PersonalitySetInput personalitySource(long memberId, Setup setup) {
        return transaction.execute(status -> {
            if (setup.groupId() != null) ownedGroup(memberId, setup.groupId());
            var candidates = em.createQuery("""
                    select q from Question q where q.major = :major and q.status = :approved and q.deletedAt is null
                    and q.rubricUnitId is not null order by q.id
                    """, Question.class).setParameter("major", QuestionMajor.PERSONALITY)
                    .setParameter("approved", QuestionStatus.APPROVED).getResultList();
            if (candidates.size() < setup.count()) throw invalid("출제할 수 있는 인성 질문이 부족해요.");
            List<Long> asked = em.createQuery("""
                    select distinct q.bankQuestionId from InterviewQuestion q where q.interviewType = :type
                    and q.bankQuestionId is not null and exists (select i from Interview i where i.session = q.session
                    and i.usersId = :member)
                    """, Long.class).setParameter("type", InterviewType.PERSONALITY).setParameter("member", memberId)
                    .getResultList();
            return new PersonalitySetInput(UUID.randomUUID().toString(), setup.company(), setup.count(),
                    candidates.stream().map(question -> new BankCandidate(question.getId(), question.getRubricUnitId(),
                            question.getContent(), question.getHint())).toList(), asked);
        });
    }

    @Override
    public long createPersonality(long memberId, Setup setup, List<PlannedQuestion> questions) {
        return transaction.execute(status -> {
            if (setup.groupId() != null) ownedGroup(memberId, setup.groupId());
            var session = start(memberId, setup, setup.groupId());
            short seq = 1;
            for (var planned : questions) {
                var question = InterviewQuestion.createFromBank(session, InterviewType.PERSONALITY, seq++,
                        planned.bankQuestionId(), planned.text(), planned.hint(), planned.intent());
                question.recordAiMeta(null, json.writeValueAsString(planned.meta()));
                em.persist(question);
            }
            return session.getId();
        });
    }

    @Override
    public long createExperience(long memberId, Setup setup, List<GeneratedQuestion> questions) {
        return transaction.execute(status -> {
            // AI를 기다리는 동안 그룹이 삭제되었을 수 있다.
            ownedGroup(memberId, setup.groupId());
            var session = start(memberId, setup, setup.groupId());
            short seq = 1;
            for (var generated : questions) {
                var question = InterviewQuestion.createGenerated(session, InterviewType.EXPERIENCE, seq++,
                        generated.text(), generated.intent(), generated.hint(), generated.competencyId());
                question.recordAiMeta(null, json.writeValueAsString(generated.meta()));
                em.persist(question);
            }
            return session.getId();
        });
    }

    private InterviewSession start(long memberId, Setup setup, Long groupId) {
        var session = InterviewSession.builder().runMode(setup.mode()).companyType(setup.company())
                .interviewDate(setup.deleteAfter()).build();
        em.persist(session);
        em.persist(Interview.builder().session(session).usersId(memberId).sectionOrder((short) 1)
                .interviewType(setup.type()).questionCount((short) setup.count()).documentGroupId(groupId).build());
        return session;
    }

    private void ownedGroup(long memberId, long groupId) {
        boolean owned = em.createQuery("""
                select count(g) from DocumentGroup g where g.id = :id and g.userId = :member and g.deletedAt is null
                """, Long.class).setParameter("id", groupId).setParameter("member", memberId).getSingleResult() > 0;
        if (!owned) throw invalid("서류 그룹을 찾지 못했어요.");
    }

    @Override
    public Optional<InterviewView> find(long memberId, long sessionId) {
        return transaction.execute(status -> {
            var section = section(memberId, sessionId);
            if (section == null || section.getSession().getStatus() != SessionStatus.IN_PROGRESS) {
                return Optional.<InterviewView>empty();
            }
            var questions = em.createQuery("""
                    select q from InterviewQuestion q where q.session.id = :id and q.mainQuestion is null order by q.seq
                    """, InterviewQuestion.class).setParameter("id", sessionId).getResultList();
            return Optional.of(new InterviewView(sessionId, section.getSession().getRunMode(),
                    section.getInterviewType(), questions.stream().map(this::view).toList()));
        });
    }

    @Override
    public QuestionText questionText(long memberId, long sessionId, long questionId) {
        return transaction.execute(status -> {
            if (section(memberId, sessionId) == null) throw new CustomException(ErrorCode.FORBIDDEN);
            var question = em.find(InterviewQuestion.class, questionId);
            if (question == null || !question.getSession().getId().equals(sessionId)) {
                throw new CustomException(ErrorCode.FORBIDDEN);
            }
            if (question.getSession().getStatus() != SessionStatus.IN_PROGRESS) throw finished();
            return new QuestionText(question.getQuestionText(), question.getSource() == InterviewQuestionSource.BANK);
        });
    }

    @Override
    public Optional<byte[]> speech(String speechKey) {
        return transaction.execute(status -> Optional.ofNullable(em.find(QuestionSpeech.class, speechKey))
                .map(QuestionSpeech::getAudio));
    }

    @Override
    public void saveSpeech(String speechKey, String voice, byte[] audio) {
        try {
            transaction.executeWithoutResult(status -> {
                if (em.find(QuestionSpeech.class, speechKey) == null) em.persist(new QuestionSpeech(speechKey, voice, audio));
            });
        } catch (DataIntegrityViolationException savedByAnotherRequest) {
            // 같은 문장을 동시에 처음 들으면 한쪽만 저장된다. 음성은 같으므로 그대로 둔다.
        }
    }

    @Override
    public Optional<String> unansweredVideoKey(long memberId, long sessionId, long questionId) {
        return transaction.execute(status -> {
            if (section(memberId, sessionId) == null) throw new CustomException(ErrorCode.FORBIDDEN);
            var question = em.find(InterviewQuestion.class, questionId);
            if (question == null || !question.getSession().getId().equals(sessionId)) {
                throw new CustomException(ErrorCode.FORBIDDEN);
            }
            if (question.getSession().getStatus() != SessionStatus.IN_PROGRESS) throw finished();
            return question.getAnsweredAt() == null ? Optional.ofNullable(question.getVideoKey()) : Optional.<String>empty();
        });
    }

    @Override
    public Optional<String> unansweredAudioKey(long memberId, long sessionId, long questionId) {
        return transaction.execute(status -> {
            if (section(memberId, sessionId) == null) throw new CustomException(ErrorCode.FORBIDDEN);
            var question = em.find(InterviewQuestion.class, questionId);
            if (question == null || !question.getSession().getId().equals(sessionId)) throw new CustomException(ErrorCode.FORBIDDEN);
            if (question.getSession().getStatus() != SessionStatus.IN_PROGRESS) throw finished();
            return question.getAnsweredAt() == null ? Optional.ofNullable(question.getAudioKey()) : Optional.<String>empty();
        });
    }

    @Override
    public void clearAudio(long questionId) {
        transaction.executeWithoutResult(status -> {
            var question = em.find(InterviewQuestion.class, questionId);
            if (question != null) question.clearAudio();
        });
    }

    @Override
    public List<String> phraseHints(long questionId) {
        return transaction.execute(status -> {
            var question = em.find(InterviewQuestion.class, questionId);
            if (question == null || question.getInterviewType() != InterviewType.CS) return List.<String>of();
            var main = question.getMainQuestion() == null ? question : question.getMainQuestion();
            if (main.getBankQuestionId() == null) return List.<String>of();
            var bank = em.find(Question.class, main.getBankQuestionId());
            // AI 서버가 받는 힌트 상한(100개, 50자)에 맞춘다.
            return bank == null ? List.<String>of() : bank.getKeywords().stream().map(keyword -> keyword.getKeyword().strip())
                    .filter(keyword -> !keyword.isEmpty() && keyword.length() <= 50).distinct().limit(100).toList();
        });
    }

    @Override
    public AnswerRecord recordAnswer(long memberId, long sessionId, long questionId, short seconds, String transcript) {
        return transaction.execute(status -> {
            var session = lockOwned(memberId, sessionId);
            if (session.getStatus() != SessionStatus.IN_PROGRESS) throw finished();
            var question = em.find(InterviewQuestion.class, questionId);
            if (question == null || !question.getSession().getId().equals(sessionId)) {
                throw new CustomException(ErrorCode.FORBIDDEN);
            }
            var main = question.isMain() ? question : question.getMainQuestion();
            var followUps = followUps(main.getId());
            if (question.getAnsweredAt() != null) {
                // 같은 답을 다시 보내면 처음 만든 꼬리질문을 돌려준다.
                QuestionView existing = question.isMain() && !followUps.isEmpty() ? view(followUps.getFirst()) : null;
                return new AnswerRecord(true, existing, null);
            }
            // 영상 키는 녹화 업로드가 따로 저장하고, null이면 기존 키를 지우지 않는다.
            question.recordAnswer(transcript, null, null, seconds, null);
            if (transcript == null) return new AnswerRecord(false, null, null);
            List<Turn> previous = new ArrayList<>();
            if (!question.isMain() && main.getAnswerText() != null) previous.add(turn(main));
            followUps.stream().filter(q -> q != question && q.getAnswerText() != null && q.getSeq() < question.getSeq())
                    .map(this::turn).forEach(previous::add);
            Bank bank = main.getInterviewType() == InterviewType.CS ? bank(main.getBankQuestionId()) : null;
            var input = new TurnInput(UUID.randomUUID().toString(), main.getInterviewType(), session.getCompanyType(),
                    turn(main), meta(main), bank, turn(question), previous, followUps.stream().map(this::meta).toList());
            return new AnswerRecord(false, null, input);
        });
    }

    @Override
    public Optional<QuestionView> applyTurn(long sessionId, long questionId, TurnOutcome outcome) {
        return transaction.execute(status -> {
            var session = em.find(InterviewSession.class, sessionId, LockModeType.PESSIMISTIC_WRITE);
            if (session == null || session.getStatus() != SessionStatus.IN_PROGRESS) return Optional.<QuestionView>empty();
            var question = em.find(InterviewQuestion.class, questionId);
            ObjectNode meta = (ObjectNode) meta(question);
            meta.setAll((ObjectNode) outcome.currentMeta());
            question.recordAiMeta(outcome.precheck(), json.writeValueAsString(meta));
            // 프론트는 꼬리질문에 다시 꼬리질문을 붙이지 않는다.
            if (!question.isMain() || outcome.followUp() == null || !followUps(questionId).isEmpty()) {
                return Optional.<QuestionView>empty();
            }
            short seq = (short) (em.createQuery("select max(q.seq) from InterviewQuestion q where q.session.id = :id",
                    Short.class).setParameter("id", sessionId).getSingleResult() + 1);
            var followUp = InterviewQuestion.createFollowUp(question, seq, outcome.followUp().text(),
                    outcome.followUp().intent(), null);
            followUp.recordAiMeta(null, json.writeValueAsString(outcome.followUp().meta()));
            em.persist(followUp);
            return Optional.of(view(followUp));
        });
    }

    @Override
    public void finish(long memberId, long sessionId) {
        transaction.executeWithoutResult(status -> {
            var session = lockOwned(memberId, sessionId);
            if (session.getStatus() == SessionStatus.ANALYZING) return;
            if (session.getStatus() != SessionStatus.IN_PROGRESS) throw finished();
            // 연습 모드에서 고르지 않은 꼬리질문은 묻지 않은 질문이라 결과에 남기지 않는다.
            em.createQuery("""
                    delete from InterviewQuestion q where q.session.id = :id and q.mainQuestion is not null
                    and q.answeredAt is null
                    """).setParameter("id", sessionId).executeUpdate();
            session.startAnalyzing();
        });
    }

    private InterviewSession lockOwned(long memberId, long sessionId) {
        if (section(memberId, sessionId) == null) throw new CustomException(ErrorCode.FORBIDDEN);
        return em.find(InterviewSession.class, sessionId, LockModeType.PESSIMISTIC_WRITE);
    }

    private Interview section(long memberId, long sessionId) {
        return em.createQuery("""
                select i from Interview i join fetch i.session where i.session.id = :id and i.usersId = :member
                order by i.sectionOrder
                """, Interview.class).setParameter("id", sessionId).setParameter("member", memberId)
                .setMaxResults(1).getResultStream().findFirst().orElse(null);
    }

    private List<InterviewQuestion> followUps(long mainId) {
        return em.createQuery("select q from InterviewQuestion q where q.mainQuestion.id = :id order by q.seq",
                InterviewQuestion.class).setParameter("id", mainId).getResultList();
    }

    private QuestionView view(InterviewQuestion question) {
        var main = question.isMain() ? question : question.getMainQuestion();
        String category = main.getInterviewType() == InterviewType.PERSONALITY ? "인성 면접" : EXPERIENCE_CATEGORY;
        if (main.getBankQuestionId() != null) {
            var bank = em.find(Question.class, main.getBankQuestionId());
            category = bank == null || bank.getCategory() == null ? category : bank.getCategory().getName();
        }
        return new QuestionView(question.getId(), category, question.getQuestionText(),
                question.getHint() == null ? "" : question.getHint());
    }

    private Turn turn(InterviewQuestion question) {
        return new Turn(question.getId(), question.isMain(), question.getQuestionText(), question.getAnswerText());
    }

    private JsonNode meta(InterviewQuestion question) {
        return question.getRubricMeta() == null ? json.createObjectNode() : json.readTree(question.getRubricMeta());
    }

    private Bank bank(Long questionId) {
        var question = questionId == null ? null : em.find(Question.class, questionId);
        if (question == null) return new Bank("", "", List.of());
        return new Bank(question.getCategory() == null ? "" : question.getCategory().getName(),
                question.getModelAnswer() == null ? "" : question.getModelAnswer(),
                question.getKeywords().stream().map(QuestionKeyword::getKeyword).toList());
    }

    /** 입력 오류가 아니라 상태 충돌이다. 프론트가 결과 화면으로 보낼 수 있게 구분한다. */
    private static CustomException finished() {
        return new CustomException(ErrorCode.INTERVIEW_STATE_CONFLICT, "이미 끝난 면접이에요.");
    }

    private static CustomException invalid(String message) {
        return new CustomException(ErrorCode.INVALID_INPUT, message);
    }
}
