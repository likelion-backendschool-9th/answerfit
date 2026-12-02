package com.likelion.answerfit.document.application.port.out;
import java.util.List;
import com.likelion.answerfit.document.domain.model.DocumentGroupView;
public interface DocumentGroupPort {
    List<DocumentGroupView> list(long memberId);
    boolean rename(long memberId, long id, String name);
    boolean delete(long memberId, long id);
}
