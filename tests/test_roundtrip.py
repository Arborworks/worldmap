import sys, os, tempfile
sys.path.insert(0, os.path.join(os.path.dirname(__file__), '..', 'tools', 'mca2tiles'))
import tilefmt
def test_exports():
    assert hasattr(tilefmt, 'decode_chunk')
