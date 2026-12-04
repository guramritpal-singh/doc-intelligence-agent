import pytest


@pytest.fixture(autouse=True)
def _isolated_log(tmp_path, monkeypatch):
    """Tests must never write into the real logs/ folder."""
    monkeypatch.setenv("PROCESSING_LOG_DIR", str(tmp_path / "logs"))
