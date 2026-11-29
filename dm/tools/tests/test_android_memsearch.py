# KIWI: Memory search, the in-game panel's Search tab (hernandez.kiwinative.kiwi.memsearch, dm/kiwi/kiwi_memsearch.c)
"""Memory search: the wiring from the panel's Search tab through Native.mem* and nxlaunch.c to the host's scanner (dm/kiwi/kiwi_memsearch.c, tested by dm/host/tests
t_kiwi_memsearch.c), and the model's steps and number handling on a JVM (skipped without a JDK)."""
import re
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
JAVA = REPO / 'android/app/src/main/java/hernandez/kiwinative'
MS = JAVA / 'kiwi/memsearch'
TEST = REPO / 'android/app/src/jvmtest/java/hernandez/kiwinative/kiwi/memsearch/MemSearchJvmTest.java'

CALLS = ('search', 'snapshot', 'compare', 'refine', 'read', 'write', 'freeze', 'unfreeze', 'unfreeze_all', 'frozen')
JNI = ('memSearch', 'memSnapshot', 'memCompare', 'memRefine', 'memWrite', 'memFreeze', 'memUnfreeze', 'memUnfreezeAll', 'memFrozen')


class Wiring(unittest.TestCase):
    def test_host_symbols_reach_the_launcher(self):
        c = (REPO / 'dm/kiwi/kiwi_memsearch.c').read_text()
        launch = (REPO / 'android/app/src/main/cpp/nxlaunch.c').read_text()
        for f in CALLS:
            self.assertIn(f'nxhost_memsearch_{f}(', c, f'the host defines {f}')
        for f in CALLS:
            if f != 'read':   # the launcher reads no bytes of its own: a refine and a snapshot do
                self.assertIn(f'#pragma weak nxhost_memsearch_{f}', launch, f'{f} is a weak reference: a host without it answers null')
        # libnxhost.map exports nxhost_*
        self.assertIn('nxhost_*;', (REPO / 'android/host/libnxhost.map').read_text())
        self.assertIn('dm/kiwi/kiwi_memsearch.c', (REPO / 'android/host/CMakeLists.txt').read_text())

    def test_host_symbols_are_visible(self):
        # the host is built with -fvisibility=hidden, so a function without default visibility is not in libnxhost.so whatever libnxhost.map says: the first build had none
        h = (REPO / 'dm/kiwi/kiwi_memsearch.h').read_text()
        self.assertIn('__attribute__((visibility("default")))', h)
        for f in CALLS:
            self.assertRegex(h, rf'MS_API [\w *]+ nxhost_memsearch_{f}\(', f'{f} is exported')
        self.assertIn('-fvisibility=hidden', (REPO / 'android/host/CMakeLists.txt').read_text())

    def test_native_declarations_match_the_jni(self):
        n = (JAVA / 'Native.java').read_text()
        launch = (REPO / 'android/app/src/main/cpp/nxlaunch.c').read_text()
        for f in JNI:
            self.assertRegex(n, rf'static native [\w\[\]]+ {f}\(', f'Native.{f}')
            self.assertIn(f'Java_hernandez_kiwinative_Native_{f}(', launch, f'JNI {f}')

    def test_bridge_answers_without_the_calls(self):
        b = (JAVA / 'MemSearchBridge.java').read_text()
        self.assertEqual(b.count('catch (UnsatisfiedLinkError'), len(JNI), 'every call of the bridge survives a host without it')

    def test_tab_is_in_the_panel(self):
        p = (JAVA / 'ModsPanel.java').read_text()
        self.assertIn('MemSearchTab.wanted(a, titleId)) names.add(SEARCH)', p)
        self.assertIn('MemSearchTab.fill(a, box, p::close,', p)
        self.assertIn('case "Search": return "search";', (JAVA / 'kiwi/ingame/KiwiSheet.java').read_text())
        self.assertTrue((REPO / 'android/app/src/kiwi/res/drawable/pis_search.xml').is_file())

    def test_the_card_never_blocks_the_ui_thread(self):
        c = (MS / 'MemSearchCard.java').read_text()
        for m in re.finditer(r'model\.(search|refine|blind|compare|write|toggleFreeze|reloadFrozen)\(', c):
            i = m.start()
            self.assertTrue(c[max(0, i - 12):i].endswith('run(() -> ') or 'worker.execute(' in c[max(0, i - 500):i], f'model.{m.group(1)} runs on the worker')

    def test_kiwi_core_has_the_same_card(self):
        nat = (JAVA / 'kiwi/plugin/ExtNative.java').read_text()
        core = (JAVA / 'kiwi/plugin/CoreMemSearch.java').read_text()
        act = (JAVA / 'kiwi/plugin/ExtActivity.java').read_text()
        for f in JNI:
            if f != 'memUnfreezeAll':   # the library clears what is held when the title ends
                self.assertRegex(nat, rf'public static native [\w\[\]]+ {f}\(', f'ExtNative.{f}')
        self.assertEqual(core.count('catch (UnsatisfiedLinkError'), 9, 'every call of Kiwi Core\'s backend (and here) survives a library made before them')
        self.assertIn('public static final int ABI = 1;', nat, 'no ABI bump: an older library only lacks the Search button')
        self.assertIn('MemSearchCard.toggle(this, root, new CoreMemSearch())', act)
        self.assertIn('MemSearchTab.allowed(this, title) || !CoreMemSearch.here()', act)
        self.assertIn('getCurrentFocus() instanceof EditText', act, "the card's field gets its keys")

    def test_no_name_of_another_project(self):
        # the feature is Memory search; where the idea came from stays out of the app and the repository
        for f in list(MS.glob('*.java')) + [JAVA / 'MemSearchBridge.java', JAVA / 'kiwi/plugin/CoreMemSearch.java', REPO / 'dm/kiwi/kiwi_memsearch.c', REPO / 'dm/kiwi/kiwi_memsearch.h']:
            self.assertIsNone(re.search(r'lemon', f.read_text(), re.I), f.name)


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class MemSearchJvm(unittest.TestCase):
    def test_model(self):
        with tempfile.TemporaryDirectory() as d:
            c = subprocess.run(['javac', '-Xlint:all', '-Werror', '-encoding', 'UTF-8', '-d', d, str(MS / 'MemSearchBackend.java'), str(MS / 'MemSearchModel.java'), str(TEST)],
                               capture_output=True, text=True)
            self.assertEqual(c.returncode, 0, c.stderr)
            r = subprocess.run(['java', '-cp', d, 'hernandez.kiwinative.kiwi.memsearch.MemSearchJvmTest'], capture_output=True, text=True)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertEqual(r.stdout.strip(), 'ok')


if __name__ == '__main__':
    unittest.main()
