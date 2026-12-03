"""긴 서류 조각내기와 고르기."""

from app.services.experience.document_excerpts import GAP, pick, split_chunks


def test_short_paragraphs_are_packed_up_to_size() -> None:
    assert split_chunks("가" * 400 + "\n\n" + "나" * 400 + "\n\n" + "다" * 400) == [
        "가" * 400 + "\n" + "나" * 400,
        "다" * 400,
    ]


def test_long_paragraph_is_cut_at_sentences_and_long_sentence_at_size() -> None:
    sentence = "가" * 600 + "."
    chunks = split_chunks(f"{sentence} {sentence}\n\n" + "나" * 2500)
    assert chunks[:2] == [sentence, sentence]
    assert [len(chunk) for chunk in chunks[2:]] == [1000, 1000, 500]


def test_pick_fills_limit_by_score_and_keeps_order() -> None:
    chunks = ["a" * 10, "b" * 10, "c" * 10, "d" * 10]
    assert pick(chunks, [0.1, 0.9, 0.2, 0.8], limit=20 + len(GAP)) == [1, 3]


def test_pick_without_scores_spreads_over_document() -> None:
    chunks = ["x" * 10] * 10
    assert pick(chunks, None, limit=5 * (10 + len(GAP))) == [0, 2, 4, 6, 8]
