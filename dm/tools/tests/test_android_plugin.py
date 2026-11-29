"""The add-on store (android/app/src/main/java/hernandez/kiwinative/kiwi/plugin with android/app/src/jvmtest's PluginJvmTest): the bundle checked and installed, the
registry, the resumable download, the socket framing and the per-title routing, on the JVM. Skipped without a JDK."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path

REPO = Path(__file__).resolve().parents[3]
APP = REPO / 'android/app/src'
PLUGIN = APP / 'main/java/hernandez/kiwinative/kiwi/plugin'
PURE = ['PluginJson', 'PluginManifest', 'PluginStore', 'PluginDownload', 'PluginIndex', 'PluginRoute', 'PluginSignature', 'ExtConfig']
SRC = [PLUGIN / (n + '.java') for n in PURE]
TEST = APP / 'jvmtest/java/hernandez/kiwinative/kiwi/plugin/PluginJvmTest.java'


@unittest.skipUnless(shutil.which('javac') and shutil.which('java'), 'no JDK')
class PluginJvm(unittest.TestCase):
    def test_rules(self):
        with tempfile.TemporaryDirectory() as d:
            c = subprocess.run(['javac', '-Xlint:all', '-Werror', '-encoding', 'UTF-8', '-d', d] + [str(s) for s in SRC] + [str(TEST)], capture_output=True, text=True)
            self.assertEqual(c.returncode, 0, c.stderr)
            r = subprocess.run(['java', '-cp', d, 'hernandez.kiwinative.kiwi.plugin.PluginJvmTest'], capture_output=True, text=True, timeout=300)
            self.assertEqual(r.returncode, 0, r.stderr)
            self.assertEqual(r.stdout.strip(), 'ok')

    def test_no_android_imports(self):
        for s in SRC:
            self.assertNotIn('import android.', s.read_text(encoding='utf-8'), s.name + ' must stay pure Java')


class Wiring(unittest.TestCase):
    """The lines in the launcher that reach the add-on: each must stay, and the add-on's name must not appear in a file of this repository's app"""
    def test_launcher_hooks(self):
        main = (APP / 'main/java/hernandez/kiwinative/MainActivity.java').read_text(encoding='utf-8')
        for needle in ('ExtLaunch.onStart(this)', 'if (hernandez.kiwinative.kiwi.plugin.ExtLaunch.enabled()) { startExtended(g); return; }', 'k.extended = true',
                       'ExtLaunch.nameFor(game, id)'):
            self.assertIn(needle, main)
        for line in main.splitlines():
            if 'plugin.Ext' in line:
                self.assertIn('KIWI', line, 'an upstream line without its marker: ' + line.strip())

    def test_manifest_and_gradle(self):
        m = (APP / 'main/AndroidManifest.xml').read_text(encoding='utf-8')
        self.assertIn('android:name="hernandez.kiwinative.kiwi.plugin.ExtActivity"', m)
        self.assertIn('android:process=":ext"', m)
        self.assertIn('android.permission.ACCESS_NETWORK_STATE', m)
        g = (REPO / 'android/app/build.gradle').read_text(encoding='utf-8')
        self.assertIn("NX_EXT_SOURCE", g)
        self.assertIn("NX_EXT_KEY", g)
        self.assertIn("NX_EXT_MASK", g)   # a mask made fresh for each build, in no source file
        self.assertIn("nxHarden", g)
        self.assertTrue((REPO / 'android/app/harden-rules.pro').is_file())

    def test_native_contract(self):
        n = (PLUGIN / 'ExtNative.java').read_text(encoding='utf-8')
        for fn in ('abiVersion', 'boot', 'setSurface', 'input', 'pause', 'resume', 'shutdown'):
            self.assertIn(' native ', n)
            self.assertRegex(n, r'native [\w.]+ ' + fn + r'\(')

    def test_core_panel_is_wired(self):
        act = (PLUGIN / 'ExtActivity.java').read_text(encoding='utf-8')
        self.assertIn('new CorePanel(', act)
        self.assertNotIn('if (action == KeyEvent.ACTION_UP) finish();', act, 'Back opens and closes the panel; it never leaves the title')
        self.assertIn('KEYCODE_BUTTON_MODE', act)
        self.assertRegex((PLUGIN / 'ExtNative.java').read_text(encoding='utf-8'), r'native double\[\] perfStats\(\)')
        panel = (PLUGIN / 'CorePanel.java').read_text(encoding='utf-8')
        for tab in ('Performance', 'Display', 'Search', 'Controls', 'General'):
            self.assertIn('"' + tab + '"', panel)
        for tile in ('Resume', 'Screenshot', 'Quick save', 'Quick load', 'Stop'):
            self.assertIn('"' + tile + '"', panel)
        prefs = (PLUGIN / 'CorePanelPrefs.java').read_text(encoding='utf-8')
        self.assertNotIn('"gpu"', prefs, 'the library reports no GPU line')


    def test_core_controls_are_wired(self):
        act = (PLUGIN / 'ExtActivity.java').read_text(encoding='utf-8')
        self.assertIn('new CoreControls(this)', act)
        self.assertIn('panel.onOpen = () -> controls.releaseAll();', act, 'the controls let go when the panel opens')
        ctl = (PLUGIN / 'CoreControls.java').read_text(encoding='utf-8')
        for key in ('KEY_A = 97', 'KEY_B = 96', 'KEY_X = 100', 'KEY_Y = 99', 'KEY_ZR = 105', 'KEY_PLUS = 108'):
            self.assertIn(key, ctl, 'the key codes the library maps (ext_entry.cpp MapKey)')
        self.assertIn('AXIS_Z = 11, AXIS_RZ = 14', ctl)
        panel = (PLUGIN / 'CorePanel.java').read_text(encoding='utf-8')
        self.assertIn('"On-screen controls"', panel)

    def test_native_sheet_is_wired(self):
        j = APP / 'main/java/hernandez/kiwinative'
        sheet = (j / 'kiwi/ingame/KiwiSheet.java').read_text(encoding='utf-8')
        for tile in ('Resume', 'Pause', 'Screenshot', 'Back up save', 'Share log', 'Stop'):
            self.assertIn('"' + tile + '"', sheet)
        self.assertFalse((j / 'kiwi/ingame/Rail.java').exists(), 'the rail is the sheet now')
        panel = (j / 'InGamePanel.java').read_text(encoding='utf-8')
        self.assertIn('new KiwiSheet(', panel)
        self.assertIn('static boolean oneMode(Activity a) { return true; }', panel, 'one sheet: the game menu and the quick menu are its tiles and tabs')
        self.assertIn('translationX(-sheet.getLayoutParams().width)', panel, 'the sheet comes in from the left')
        self.assertIn('Gravity.START));', (j / 'SidePanel.java').read_text(encoding='utf-8'))


if __name__ == '__main__':
    unittest.main()
