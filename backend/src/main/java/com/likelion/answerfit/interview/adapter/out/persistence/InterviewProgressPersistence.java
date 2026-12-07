package com.likelion.answerfit.interview.adapter.out.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.likelion.answerfit.document.entity.CompetencyKind;
import com.likelion.answerfit.document.entity.DocType;
import com.likelion.answerfit.experience.application.port.out.ExperiencePort;
import com.likelion.answerfit.experience.domain.model.Experience;
import com.likelion.answerfit.document.entity.Document;
import com.likelion.answerfit.document.entity.DocumentCompetency;
import com.likelion.answerfit.global.exception.CustomException;
import com.likelion.answerfit.global.exception.ErrorCode;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.InterviewView;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.QuestionView;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Section;
import com.likelion.answerfit.interview.application.port.in.InterviewProgressUseCase.Setup;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Bank;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.BankCandidate;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PersonalitySetInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PlannedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Competency;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Embedding;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Embeddings;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.ExperienceDetail;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.RegisteredExperience;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.CoreValue;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.GeneratedQuestion;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtQuestionInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtQuestions;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.QuestionSetInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.SourceDocument;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Turn;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.TurnInput;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.TurnOutcome;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;
import com.likelion.answerfit.interview.application.port.out.InterviewStore.UnansweredVideo;
import com.likelion.answerfit.interview.entity.Interview;
import com.likelion.answerfit.interview.entity.InterviewPt;
import com.likelion.answerfit.interview.entity.InterviewPtArticle;
import com.likelion.answerfit.interview.entity.PtPhase;
import com.likelion.answerfit.interview.entity.InterviewQuestion;
import com.likelion.answerfit.interview.entity.InterviewQuestionSource;
import com.likelion.answerfit.interview.entity.InterviewSession;
import com.likelion.answerfit.interview.entity.QuestionSpeech;
import com.likelion.answerfit.interview.entity.InterviewType;
import com.likelion.answerfit.interview.entity.SessionStatus;
import com.likelion.answerfit.question.entity.Question;
import com.likelion.answerfit.question.entity.QuestionEmbedding;
import com.likelion.answerfit.question.entity.QuestionKeyword;
import com.likelion.answerfit.question.entity.QuestionMajor;
import com.likelion.answerfit.question.entity.QuestionStatus;
import com.likelion.answerfit.user.application.port.in.UsageUseCase;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@Repository
public class InterviewProgressPersistence implements InterviewStore {

    private static final String EXPERIENCE_CATEGORY = "경험 면접";
    // 질문 생성 프롬프트가 길어지지 않게 최근에 등록한 경험만 보낸다.
    /** 질문 생성과 경험 적합도에 보내는 최근 등록 경험 수 */
    public static final int MAX_EXPERIENCES = 10;
    private static final int EXPERIENCE_TEXT_BUDGET = 15_000;

    private final EntityManager em;
    private final TransactionTemplate transaction;
    private final JsonMapper json;
    private final ExperiencePort experiences;
    private final UsageUseCase usages;

    public InterviewProgressPersistence(EntityManager em, PlatformTransactionManager transactions, JsonMapper json,
            ExperiencePort experiences, UsageUseCase usages) {
        this.em = em;
        this.experiences = experiences;
        this.transaction = new TransactionTemplate(transactions);
        this.json = json;
        this.usages = usages;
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
                    experiences.findRecentByUserId(memberId, MAX_EXPERIENCES).stream()
                            .map(InterviewProgressPersistence::registered).toList());
        });
    }

    public static RegisteredExperience registered(Experience experience) {
        // 최근 10개의 메타데이터·키워드·본문·성과를 합쳐 최대 15,000자다. 원본 저장값은 바꾸지 않는다.
        var budget = new TextBudget(EXPERIENCE_TEXT_BUDGET / MAX_EXPERIENCES);
        var profile = experience.getProfile();
        String title = budget.take(profile.title());
        String type = budget.take(profile.type() == null ? null : profile.type().name());
        String organization = budget.take(profile.organization());
        String role = budget.take(profile.role());
        var details = new ArrayList<ExperienceDetail>();
        for (var detail : experience.getDetails()) {
            if (budget.remaining == 0) break;
            var keywords = detail.getKeywords().stream().map(budget::take).filter(value -> !value.isEmpty()).toList();
            details.add(new ExperienceDetail(keywords, budget.take(detail.getContent()), budget.take(detail.getPerformance())));
        }
        return new RegisteredExperience(experience.getId(), title, type, organization, role, details);
    }

    private static final class TextBudget {
        private int remaining;

        TextBudget(int remaining) {
            this.remaining = remaining;
        }

        String take(String value) {
            if (value == null) return null;
            int end = Math.min(value.length(), remaining);
            if (end > 0 && end < value.length() && Character.isHighSurrogate(value.charAt(end - 1))) end--;
            remaining -= end;
            return value.substring(0, end);
        }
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
                            question.getContent(), question.getHint())).toList(), asked, personalityValues(setup));
        });
    }

    private List<CoreValue> personalityValues(Setup setup) {
        var values = new ArrayList<CoreValue>();
        setup.coreValues().forEach(name -> values.add(new CoreValue(null, name)));
        for (var value : coreValues(setup.groupId())) {
            if (values.stream().noneMatch(existing -> existing.name().equals(value.name()))) values.add(value);
        }
        return values;
    }

    /** 서류 그룹의 직무기술서에서 뽑은 핵심가치(#108). 그룹이 없으면 비어 있다 */
    private List<CoreValue> coreValues(Long groupId) {
        if (groupId == null) return List.of();
        return em.createQuery("""
                select c from DocumentCompetency c where c.document.documentGroup.id = :group
                and c.document.deletedAt is null and c.kind = :kind order by c.document.id, c.sortOrder
                """, DocumentCompetency.class).setParameter("group", groupId).setParameter("kind", CompetencyKind.CORE_VALUE)
                .getResultList().stream().map(value -> new CoreValue(value.getId(), value.getName())).toList();
    }

    @Override
    public long create(long memberId, Setup setup, List<SectionPlan> sections) {
        return transaction.execute(status -> {
            // AI를 기다리는 동안 그룹이 삭제되었을 수 있다.
            if (setup.groupId() != null) ownedGroup(memberId, setup.groupId());
            // AI 호출은 끝난 뒤이며, 회원 잠금과 한도 확인·회차 저장을 한 트랜잭션에서 처리한다. 묶어도 1회로 센다.
            usages.requireRemainingForUpdate(memberId);
            var session = InterviewSession.builder().runMode(setup.mode()).companyType(setup.company())
                    .interviewDate(setup.deleteAfter()).coreValues(setup.coreValues()).speechVoice(setup.voice())
                    .speechRate(setup.rate()).build();
            em.persist(session);
            short order = 1;
            short seq = 1;
            for (var plan : sections) {
                var type = plan.section().type();
                // 서류는 경험·인성 섹션에만 쓴다.
                em.persist(Interview.builder().session(session).usersId(memberId).sectionOrder(order++)
                        .interviewType(type).questionCount((short) plan.section().count())
                        .documentGroupId(type == InterviewType.CS ? null : setup.groupId()).build());
                for (var question : questions(session, plan, seq)) {
                    em.persist(question);
                    seq++;
                }
                if (plan.pt() != null) startPt(session.getId(), plan.pt());
            }
            return session.getId();
        });
    }

    private List<InterviewQuestion> questions(InterviewSession session, SectionPlan plan, short first) {
        short seq = first;
        List<InterviewQuestion> questions = new ArrayList<>();
        switch (plan.section().type()) {
            case CS -> {
                List<Long> ids = new ArrayList<>(em.createQuery("""
                        select q.id from Question q where q.major = :major and q.status = :approved and q.deletedAt is null
                        and q.modelAnswer is not null and q.modelAnswer <> ''
                        """, Long.class).setParameter("major", QuestionMajor.CS)
                        .setParameter("approved", QuestionStatus.APPROVED).getResultList());
                // 모범답안이 있어야 답변을 판정할 수 있다.
                if (ids.size() < plan.section().count()) throw invalid("출제할 수 있는 CS 질문이 부족해요.");
                Collections.shuffle(ids);
                for (Long id : ids.subList(0, plan.section().count())) {
                    var bank = em.find(Question.class, id);
                    questions.add(InterviewQuestion.createFromBank(session, InterviewType.CS, seq++, id, bank.getContent(),
                            bank.getHint()));
                }
            }
            case PERSONALITY -> {
                for (var planned : plan.planned()) {
                    // 문제은행 ID가 없으면 AI가 핵심가치로 만든 질문이다.
                    var question = planned.bankQuestionId() == null
                            ? InterviewQuestion.createGenerated(session, InterviewType.PERSONALITY, seq++, planned.text(),
                                    planned.intent(), planned.hint(), null)
                            : InterviewQuestion.createFromBank(session, InterviewType.PERSONALITY, seq++,
                                    planned.bankQuestionId(), planned.text(), planned.hint(), planned.intent());
                    question.recordAiMeta(null, json.writeValueAsString(planned.meta()));
                    questions.add(question);
                }
            }
            case EXPERIENCE -> {
                for (var generated : plan.generated()) {
                    var question = InterviewQuestion.createGenerated(session, InterviewType.EXPERIENCE, seq++,
                            generated.text(), generated.intent(), generated.hint(), generated.competencyId());
                    question.recordAiMeta(null, json.writeValueAsString(generated.meta()));
                    questions.add(question);
                }
            }
            // 발표만 먼저 두고, 질의응답 질문은 발표를 마친 뒤 만든다.
            case PT -> questions.add(InterviewQuestion.createGenerated(session, InterviewType.PT, seq,
                    InterviewPt.presentationText(session.getCompanyType()), InterviewPt.PRESENTATION_INTENT, null, null));
        }
        return questions;
    }

    private void startPt(long sessionId, InterviewStore.PtStart start) {
        em.persist(new InterviewPt(sessionId, start.shownAt()));
        short seq = 1;
        for (var article : start.articles()) {
            em.persist(new InterviewPtArticle(sessionId, seq++, article.title(), article.summary(), article.press(),
                    article.url(), article.publishedAt()));
        }
        for (var task : start.tasks()) {
            em.persist(InterviewPtArticle.task(sessionId, seq++, task.taskId(), task.title(), task.instruction(),
                    task.track(), task.background(), task.artifact()));
        }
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
                    select q from InterviewQuestion q where q.session.id = :id
                    and (q.mainQuestion is null or q.interviewType = :pt) order by q.seq
                    """, InterviewQuestion.class).setParameter("id", sessionId).setParameter("pt", InterviewType.PT)
                    .getResultList();
            // PT 질의응답은 발표의 꼬리질문이지만 화면에는 차례로 묻는 질문이라 같이 보낸다.
            var sections = em.createQuery("""
                    select i from Interview i where i.session.id = :id and i.usersId = :member order by i.sectionOrder
                    """, Interview.class).setParameter("id", sessionId).setParameter("member", memberId).getResultList()
                    .stream().map(part -> new Section(part.getInterviewType(), part.getQuestionCount())).toList();
            return Optional.of(new InterviewView(sessionId, section.getSession().getRunMode(),
                    section.getInterviewType(), sections, questions.stream().map(this::view).toList()));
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
            var session = question.getSession();
            return new QuestionText(question.getQuestionText(), question.getSource() == InterviewQuestionSource.BANK,
                    session.getSpeechVoice(), session.getSpeechRate());
        });
    }

    @Override
    public Optional<byte[]> speech(String speechKey) {
        return transaction.execute(status -> Optional.ofNullable(em.find(QuestionSpeech.class, speechKey))
                .map(QuestionSpeech::getAudio));
    }

    @Override
    public int deleteSpeechesBefore(Instant cutoff) {
        return transaction.execute(status -> em.createQuery("delete from QuestionSpeech s where s.createdAt < :cutoff")
                .setParameter("cutoff", cutoff).executeUpdate());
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
    public Optional<UnansweredVideo> unansweredVideo(long memberId, long sessionId, long questionId) {
        return transaction.execute(status -> {
            if (section(memberId, sessionId) == null) throw new CustomException(ErrorCode.FORBIDDEN);
            var question = em.find(InterviewQuestion.class, questionId);
            if (question == null || !question.getSession().getId().equals(sessionId)) {
                throw new CustomException(ErrorCode.FORBIDDEN);
            }
            if (question.getSession().getStatus() != SessionStatus.IN_PROGRESS) throw finished();
            if (question.getAnsweredAt() != null) return Optional.<UnansweredVideo>empty();
            // 따로 녹음한 음성이 영상보다 작고 STT가 바로 읽는 형식이다.
            String key = question.getAudioKey() != null ? question.getAudioKey() : question.getVideoKey();
            if (key == null) return Optional.<UnansweredVideo>empty();
            var main = question.isMain() ? question : question.getMainQuestion();
            List<String> hints = main.getInterviewType() == InterviewType.CS && main.getBankQuestionId() != null
                    ? em.createQuery("select k.keyword from QuestionKeyword k where k.question.id = :id order by k.sortOrder",
                            String.class).setParameter("id", main.getBankQuestionId()).getResultList()
                    : List.of();
            return Optional.of(new UnansweredVideo(key, hints));
        });
    }

    @Override
    public void clearAudio(long questionId, String audioKey) {
        transaction.executeWithoutResult(status -> {
            var question = em.find(InterviewQuestion.class, questionId);
            if (question != null) question.clearAudio(audioKey);
        });
    }

    @Override
    public AnswerRecord recordAnswer(long memberId, long sessionId, long questionId, short seconds, String transcript,
            Short gazeScore) {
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
                QuestionView existing = question.isMain() && !followUps.isEmpty()
                        && main.getInterviewType() != InterviewType.PT ? view(followUps.getFirst()) : null;
                return new AnswerRecord(true, existing, null, null);
            }
            // 영상 키는 녹화 업로드가 따로 저장하고, null이면 기존 키를 지우지 않는다.
            // 음성 키는 파일을 지운 뒤 clearAudio로 지운다. 먼저 지우면 삭제에 실패한 파일을 다시 찾지 못한다.
            if (isPresentation(question) && em.find(InterviewPt.class, sessionId).getPhase() != PtPhase.PRESENTING) {
                throw new CustomException(ErrorCode.INTERVIEW_STATE_CONFLICT, "발표를 시작한 뒤에 녹화를 보낼 수 있어요.");
            }
            String audioKey = question.getAudioKey();
            question.recordAnswer(transcript, audioKey, null, seconds, gazeScore);
            // PT는 턴 점검과 꼬리질문 없이 끝난 뒤 한 번에 판정한다(pt.json _qna_rules.turn).
            if (transcript == null || main.getInterviewType() == InterviewType.PT) {
                return new AnswerRecord(false, null, null, audioKey);
            }
            List<Turn> previous = new ArrayList<>();
            if (!question.isMain() && main.getAnswerText() != null) previous.add(turn(main));
            followUps.stream().filter(q -> q != question && q.getAnswerText() != null && q.getSeq() < question.getSeq())
                    .map(this::turn).forEach(previous::add);
            Bank bank = main.getInterviewType() == InterviewType.CS ? bank(main.getBankQuestionId()) : null;
            var input = new TurnInput(UUID.randomUUID().toString(), main.getInterviewType(), session.getCompanyType(),
                    turn(main), meta(main), bank, turn(question), previous, followUps.stream().map(this::meta).toList());
            return new AnswerRecord(false, null, input, audioKey);
        });
    }

    @Override
    public Optional<PtQuestionInput> ptQuestionSource(long sessionId, long questionId) {
        return transaction.execute(status -> {
            var question = em.find(InterviewQuestion.class, questionId);
            var pt = em.find(InterviewPt.class, sessionId);
            if (question == null || !isPresentation(question) || question.getAnsweredAt() == null || pt == null
                    || pt.getPhase() != PtPhase.PRESENTING) {
                return Optional.<PtQuestionInput>empty();
            }
            var article = em.find(InterviewPtArticle.class, pt.getSelectedArticleId());
            int count = em.createQuery("select i.questionCount from Interview i where i.session.id = :id", Short.class)
                    .setParameter("id", sessionId).setMaxResults(1).getSingleResult();
            int seconds = question.getAnswerSeconds() == null ? 0 : question.getAnswerSeconds();
            return Optional.of(new PtQuestionInput(UUID.randomUUID().toString(), question.getSession().getCompanyType(),
                    article.getTaskId(), article.getTitle(), article.getSummary(), article.getPress(),
                    question.getAnswerText() == null ? "" : question.getAnswerText(), pt.getMemo() == null ? "" : pt.getMemo(),
                    seconds, count));
        });
    }

    @Override
    public void addPtQuestions(long sessionId, PtQuestions generated) {
        transaction.executeWithoutResult(status -> {
            var session = em.find(InterviewSession.class, sessionId, LockModeType.PESSIMISTIC_WRITE);
            var pt = em.find(InterviewPt.class, sessionId);
            // 다른 요청이 먼저 만들었거나 그사이 면접이 끝났으면 그대로 둔다.
            if (session.getStatus() != SessionStatus.IN_PROGRESS || pt.getPhase() != PtPhase.PRESENTING) return;
            short seq = (short) (em.createQuery("select max(q.seq) from InterviewQuestion q where q.session.id = :id",
                    Short.class).setParameter("id", sessionId).getSingleResult() + 1);
            // 발표와 질의응답을 한 스레드로 판정하도록 질의응답을 발표의 꼬리질문으로 둔다.
            var presentation = em.createQuery("""
                    select q from InterviewQuestion q where q.session.id = :id and q.mainQuestion is null
                    and q.intent = :intent
                    """, InterviewQuestion.class).setParameter("id", sessionId)
                    .setParameter("intent", InterviewPt.PRESENTATION_INTENT).getSingleResult();
            presentation.recordAiMeta(presentation.getAnswerPrecheck(), json.writeValueAsString(generated.presentationMeta()));
            for (var item : generated.questions()) {
                var question = InterviewQuestion.createFollowUp(presentation, seq++, item.text(), item.intent(), null);
                question.recordAiMeta(null, json.writeValueAsString(item.meta()));
                em.persist(question);
            }
            pt.openQna();
        });
    }

    private static boolean isPresentation(InterviewQuestion question) {
        return question.getInterviewType() == InterviewType.PT && InterviewPt.PRESENTATION_INTENT.equals(question.getIntent());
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
        String category = switch (main.getInterviewType()) {
            case PERSONALITY -> "인성 면접";
            case PT -> question.isMain() ? "PT 발표" : "PT 질의응답";
            default -> EXPERIENCE_CATEGORY;
        };
        if (main.getBankQuestionId() != null) {
            var bank = em.find(Question.class, main.getBankQuestionId());
            category = bank == null || bank.getCategory() == null ? category : bank.getCategory().getName();
        }
        return new QuestionView(question.getId(), main.getInterviewType(), category, question.getQuestionText(),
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
        if (question == null) return new Bank("", "", List.of(), null);
        String answer = question.getModelAnswer() == null ? "" : question.getModelAnswer();
        var stored = em.find(QuestionEmbedding.class, question.getId());
        // 임베딩한 뒤 모범답안이 바뀌었으면 보내지 않는다. AI 서버가 지금 모범답안으로 다시 만든다.
        var embedding = stored != null && stored.getContentHash().equals(sha256(answer))
                ? new Embedding(stored.getEmbeddingModel(), stored.getEmbedding()) : null;
        return new Bank(question.getCategory() == null ? "" : question.getCategory().getName(), answer,
                question.getKeywords().stream().map(QuestionKeyword::getKeyword).toList(), embedding);
    }

    @Override
    public List<ModelAnswer> staleModelAnswers(int limit) {
        return transaction.execute(status -> {
            var rows = em.createQuery("""
                    select q.id, q.modelAnswer, e.contentHash from Question q left join QuestionEmbedding e
                    on e.questionId = q.id where q.major = :major and q.status = :approved and q.deletedAt is null
                    and q.modelAnswer is not null and q.modelAnswer <> '' order by q.id
                    """, Object[].class).setParameter("major", QuestionMajor.CS)
                    .setParameter("approved", QuestionStatus.APPROVED).getResultList();
            // shortcut: 해시를 자바에서 비교해 승인 CS 질문을 모두 읽는다. 수천 건을 넘으면 해시를 questions에 둔다.
            return rows.stream().filter(row -> !sha256((String) row[1]).equals(row[2]))
                    .limit(limit).map(row -> new ModelAnswer((Long) row[0], (String) row[1])).toList();
        });
    }

    @Override
    public void saveModelAnswerEmbeddings(List<ModelAnswer> answers, Embeddings embeddings) {
        if (embeddings.vectors().size() != answers.size()) throw new IllegalArgumentException("임베딩 개수가 다릅니다.");
        transaction.executeWithoutResult(status -> {
            for (int index = 0; index < answers.size(); index++) {
                var answer = answers.get(index);
                float[] vector = embeddings.vectors().get(index);
                var stored = em.find(QuestionEmbedding.class, answer.questionId());
                if (stored == null) {
                    em.persist(new QuestionEmbedding(answer.questionId(), embeddings.model(), vector, sha256(answer.text())));
                } else {
                    stored.replace(embeddings.model(), vector, sha256(answer.text()));
                }
            }
        });
    }

    private static String sha256(String text) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                    .digest(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** 입력 오류가 아니라 상태 충돌이다. 프론트가 결과 화면으로 보낼 수 있게 구분한다. */
    private static CustomException finished() {
        return new CustomException(ErrorCode.INTERVIEW_STATE_CONFLICT, "이미 끝난 면접이에요.");
    }

    private static CustomException invalid(String message) {
        return new CustomException(ErrorCode.INVALID_INPUT, message);
    }
}
