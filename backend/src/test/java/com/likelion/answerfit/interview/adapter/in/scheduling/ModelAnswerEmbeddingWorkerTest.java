package com.likelion.answerfit.interview.adapter.in.scheduling;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.AiFailure;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.Embeddings;
import com.likelion.answerfit.interview.application.port.out.InterviewStore;
import com.likelion.answerfit.interview.application.port.out.InterviewStore.ModelAnswer;

class ModelAnswerEmbeddingWorkerTest {
    private final InterviewStore store = mock(InterviewStore.class);
    private final InterviewAi ai = mock(InterviewAi.class);
    private final ModelAnswerEmbeddingWorker worker = new ModelAnswerEmbeddingWorker(store, ai);

    @Test
    void 긴_답안을_예산_이하로_나누고_순서대로_저장한다() throws Exception {
        var answers = answers("힣".repeat(2000));
        when(store.staleModelAnswers(100)).thenReturn(answers);
        when(ai.embedModelAnswers(anyString(), anyList())).thenAnswer(call -> {
            List<String> texts = call.getArgument(1);
            assertThat(texts.stream().mapToInt(text -> text.getBytes(StandardCharsets.UTF_8).length).sum())
                    .isLessThanOrEqualTo(ModelAnswerEmbeddingWorker.BYTE_BUDGET);
            return new Embeddings("test", texts.stream().map(text -> new float[]{1}).toList());
        });
        worker.fill();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ModelAnswer>> batches = ArgumentCaptor.forClass(List.class);
        verify(store, times(3)).saveModelAnswerEmbeddings(batches.capture(), any());
        assertThat(batches.getAllValues().stream().flatMap(List::stream).toList()).containsExactlyElementsOf(answers);
    }

    @Test
    void 앞_묶음이_실패해도_뒤_묶음은_저장한다() throws Exception {
        var answers = answers("힣".repeat(2000));
        when(store.staleModelAnswers(100)).thenReturn(answers);
        when(ai.embedModelAnswers(anyString(), anyList())).thenThrow(new AiFailure("실패"))
                .thenReturn(new Embeddings("test", List.of(new float[]{1})));
        worker.fill();
        verify(store, never()).saveModelAnswerEmbeddings(eq(answers.subList(0, 40)), any());
        verify(store).saveModelAnswerEmbeddings(eq(answers.subList(40, 80)), any());
        verify(store).saveModelAnswerEmbeddings(eq(answers.subList(80, 100)), any());
    }

    @Test
    void 짧은_답안은_한번에_보낸다() throws Exception {
        var answers = answers("answer");
        when(store.staleModelAnswers(100)).thenReturn(answers);
        when(ai.embedModelAnswers(anyString(), anyList())).thenReturn(new Embeddings("test", List.of(new float[]{1})));
        worker.fill();
        verify(ai, times(1)).embedModelAnswers(anyString(), eq(answers.stream().map(ModelAnswer::text).toList()));
        verify(store).saveModelAnswerEmbeddings(eq(answers), any());
    }

    private List<ModelAnswer> answers(String text) {
        return IntStream.range(0, 100).mapToObj(index -> new ModelAnswer(index, text)).toList();
    }
}
