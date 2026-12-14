import sys, os, subprocess
HERE = os.path.dirname(__file__)


def test_block_colors_resource_is_current():
    # mod/resources/block-colors.txt must match tools/mca2tiles/colors.py (run tools/gen_block_colors.py to refresh it)
    assert subprocess.call([sys.executable, '-I', os.path.join(HERE, '..', 'tools', 'gen_block_colors.py'), '--check']) == 0


if __name__ == "__main__":
    test_block_colors_resource_is_current()
    print("PASS test_block_colors_resource_is_current")
