package com.likelion.answerfit.document.application.port.in;
import java.util.List;
import com.likelion.answerfit.document.domain.model.DocumentGroupView;
public interface DocumentGroupUseCase {
    List<DocumentGroupView> list(long memberId);
    void rename(long memberId, long id, String name);
    void delete(long memberId, long id);
}
