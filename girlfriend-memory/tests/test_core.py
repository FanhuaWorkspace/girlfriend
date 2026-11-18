import pytest

from app import core


@pytest.mark.parametrize(
    "score,expected",
    [
        (0.99, "DUPLICATE"),
        (0.92, "DUPLICATE"),
        (0.91, "POSSIBLE_CONFLICT"),
        (0.80, "POSSIBLE_CONFLICT"),
        (0.79, "NEW"),
        (0.10, "NEW"),
    ],
)
def test_similarity_verdict(score, expected):
    assert core.similarity_verdict(score) == expected


def test_check_version_ok():
    core.check_version(3, 3)


def test_check_version_conflict():
    with pytest.raises(core.VersionConflict) as exc:
        core.check_version(2, 3)
    assert "expected 2" in str(exc.value)
    assert "current 3" in str(exc.value)


def test_normalize_content():
    assert core.normalize_content("  我   在学\n Rust ") == "我 在学 Rust"


@pytest.mark.parametrize(
    "text,expected",
    [
        ("我最近在学 Rust", True),
        ("好的", False),
        ("嗯", False),
        ("", False),
        ("   ", False),
    ],
)
def test_should_store(text, expected):
    assert core.should_store(text) is expected
