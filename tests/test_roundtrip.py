import sys, os, tempfile
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'tools', 'mca2tiles'))
import tilefmt
def test_exports():
    assert hasattr(tilefmt, 'decode_chunk')


if __name__ == "__main__":  # lets the check run without pytest: python3 tests/test_roundtrip.py
    for _name, _fn in sorted(globals().items()):
        if _name.startswith("test_") and callable(_fn):
            _fn()
            print("PASS", _name)
