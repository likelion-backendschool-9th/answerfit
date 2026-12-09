package com.likelion.answerfit.interview.application.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import com.likelion.answerfit.interview.application.port.out.InterviewAi;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.AiFailure;
import com.likelion.answerfit.interview.application.port.out.InterviewAi.PtTask;

/** 공기업 PT: AI 서버의 NCS 발표과제 중 후보 3개를 무작위로 고른다. 사기업의 PtArticlePicker와 같은 자리다. */
public final class PtTaskPicker {

    static final int CANDIDATES = PtArticlePicker.CANDIDATES;

    private final Random random;

    public PtTaskPicker(Random random) {
        this.random = random;
    }

    /** AI 서버에 닿지 못하거나 과제가 3개보다 적으면 Unavailable이다. */
    public List<PtTask> pick(InterviewAi ai) throws Unavailable {
        if (ai == null) throw new Unavailable();
        List<PtTask> tasks;
        try {
            tasks = new ArrayList<>(ai.publicPtTasks(UUID.randomUUID().toString()));
        } catch (AiFailure failure) {
            throw new Unavailable();
        }
        if (tasks.size() < CANDIDATES) throw new Unavailable();
        Collections.shuffle(tasks, random);
        return List.copyOf(tasks.subList(0, CANDIDATES));
    }

    /** 과제 후보를 만들지 못했다. */
    public static final class Unavailable extends Exception {
        public Unavailable() {
            super("공기업 PT 과제 후보가 모자라다");
        }
    }
}
