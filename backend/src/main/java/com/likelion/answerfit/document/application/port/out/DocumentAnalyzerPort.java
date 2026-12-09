package com.likelion.answerfit.document.application.port.out;

public interface DocumentAnalyzerPort {
    boolean configured();

    DocumentAnalysisPort.Result analyze(DocumentAnalysisPort.Input input) throws Exception;
}
