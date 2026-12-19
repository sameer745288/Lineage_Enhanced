#!/usr/bin/env python3
#
# SPDX-FileCopyrightText: 2026 sameer745288
# SPDX-License-Identifier: Apache-2.0
#
"""Compatibility checks and optional patches for Lineage_Enhanced.

  check            compare the synced Settings with what this repository expects
  accept           record the synced Settings as reviewed
  patch status     show whether patches/ is applied
  patch apply      apply patches/ (does nothing for patches already applied)
  patch revert     remove them again

The build never runs this tool, and only "patch" touches other repositories.
"""

import argparse
import hashlib
import json
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
SETTINGS = 'packages/apps/Settings'
BASELINE = REPO / 'compat/baseline.json'
ANDROID = '{http://schemas.android.com/apk/res/android}'

# The Settings API that about/src uses. The compiler finds these too. Here they fail in a second.
APIS = {
    'deviceinfo/aboutphone/MyDeviceInfoFragment.java': [
        r'public class MyDeviceInfoFragment extends DashboardFragment',
        r'R\.xml\.my_device_info\b', r'"my_device_info_header"',
        r'config_show_device_header_in_device_info'],
    'dashboard/DashboardFragment.java': [
        r'protected void displayResourceTilesToScreen\(PreferenceScreen',
        r'public String getCategoryKey\(\)', r'protected boolean displayTile\(Tile',
        r'protected <T extends AbstractPreferenceController> T use\('],
    'deviceinfo/hardwareinfo/HardwareInfoFragment.java': [r'R\.xml\.hardware_info\b'],
    'deviceinfo/HardwareInfoPreferenceController.java': [r'public static String getDeviceModel\(\)'],
    'deviceinfo/PhoneNumberPreferenceController.java': [r'"basic_info_category"'],
    'deviceinfo/simstatus/SimStatusPreferenceController.java': [r'"device_detail_category"'],
    'deviceinfo/imei/ImeiInfoPreferenceController.java': [r'"device_detail_category"'],
    'deviceinfo/aboutphone/MyDeviceInfoScreen.kt': [r'"device_detail_category"'],
    'deviceinfo/firmwareversion/SecurityPatchLevelPreferenceController.java': [
        r'public SecurityPatchLevelPreferenceController\(Context context, String key\)'],
    'deviceinfo/firmwareversion/KernelVersionPreferenceController.java': [
        r'public KernelVersionPreferenceController\(Context context, String'],
    'system/SystemUpdatePreferenceController.kt': [
        r'class SystemUpdatePreferenceController\(context: Context, preferenceKey: String\)'],
    'core/SubSettingLauncher.java': [
        r'setDestination\(String', r'setArguments\(Bundle', r'setTitleText\(CharSequence'],
    'SettingsActivity.java': [r'EXTRA_FRAGMENT_ARG_KEY\b', r'EXTRA_SHOW_FRAGMENT_ARGUMENTS\b'],
}
SCREENS = ('my_device_info', 'hardware_info')


def find_top(start):
    for path in [start, *start.parents]:
        if (path / 'build/envsetup.sh').exists() or (path / SETTINGS).is_dir():
            return path
    sys.exit('error: no Android source tree above this repository. Use --top.')


def preferences(path):
    """Key -> (tag, attributes) of every preference, and the category that holds it."""
    found, parents = {}, {}

    def walk(element, parent):
        key = element.get(ANDROID + 'key')
        if key:
            found[key] = (element.tag, dict(element.attrib))
            parents[key] = parent
        for child in element:
            walk(child, key)
    walk(ET.parse(path).getroot(), None)
    return found, parents


def check_screen(top, name):
    """Upstream preferences must all be in our replacement, with the same attributes."""
    problems = []
    upstream_path = top / SETTINGS / f'res/xml/{name}.xml'
    if not upstream_path.exists():
        return [f'{name}.xml: upstream removed this screen, so our replacement has no effect']
    upstream, upstream_parents = preferences(upstream_path)
    ours, our_parents = preferences(REPO / f'settings/res/xml/{name}.xml')
    for key, (tag, attributes) in upstream.items():
        if key not in ours:
            problems.append(f'{name}.xml: upstream has "{key}", which our screen lacks')
            continue
        our_tag, our_attributes = ours[key]
        if tag != our_tag:
            problems.append(f'{name}.xml: "{key}" is now <{tag}>, ours is <{our_tag}>')
        for attribute, value in attributes.items():
            if our_attributes.get(attribute) != value:
                short = attribute.split('}')[-1]
                problems.append(f'{name}.xml: "{key}" has {short}="{value}" upstream, '
                                f'ours has "{our_attributes.get(attribute)}"')
        # The metadata binding and the SIM controllers look inside this category.
        if upstream_parents[key] == 'device_detail_category' \
                and our_parents[key] != 'device_detail_category' \
                and key != 'lineage_os_version':
            problems.append(f'{name}.xml: "{key}" has to stay in device_detail_category')
    for key in ours:
        if key not in upstream and not key.startswith('enhanced_'):
            problems.append(f'{name}.xml: upstream removed "{key}"')
    return problems


def check_apis(top):
    problems = []
    for name, patterns in APIS.items():
        path = top / SETTINGS / 'src/com/android/settings' / name
        if not path.exists():
            problems.append(f'{name}: the file is gone upstream')
            continue
        text = path.read_text()
        problems += [f'{name}: no match for {pattern}'
                     for pattern in patterns if not re.search(pattern, text)]
    return problems


def check_manifest(top):
    upstream = ET.parse(top / SETTINGS / 'AndroidManifest.xml').getroot().attrib
    ours = ET.parse(REPO / 'settings/AndroidManifest.xml').getroot().attrib
    return [f'AndroidManifest.xml: root attribute {key.split("}")[-1]} is '
            f'"{upstream.get(key)}" upstream, ours is "{ours.get(key)}"'
            for key in sorted(set(upstream) | set(ours)) if upstream.get(key) != ours.get(key)]


def settings_module(top):
    """The android_app block that our app mirrors, without comments and spacing."""
    text = re.sub(r'//[^\n]*', '', (top / SETTINGS / 'Android.bp').read_text())
    for match in re.finditer(r'^android_app \{.*?^\}', text, re.M | re.S):
        if re.search(r'name: "Settings",', match.group()):
            return ' '.join(match.group().split())
    return ''


def fingerprint(top):
    return hashlib.sha256(settings_module(top).encode()).hexdigest()


def check(top):
    if not (top / SETTINGS).is_dir():
        sys.exit(f'error: {SETTINGS} is not in {top}. Sync the source first.')
    problems = []
    for name in SCREENS:
        problems += check_screen(top, name)
    problems += check_apis(top) + check_manifest(top)
    expected = json.loads(BASELINE.read_text())['settings_module_sha256']
    if fingerprint(top) != expected:
        problems.append('Android.bp: the upstream "Settings" app module changed. Mirror the change '
                        'in LineageEnhancedSettings, then run "accept"')
    if problems:
        print('Lineage_Enhanced does not match this Settings source:')
        for problem in problems:
            print('  - ' + problem)
        print('Update the files above, or build with LINEAGE_ENHANCED_ABOUT := false.')
        return 1
    print('Lineage_Enhanced matches this Settings source.')
    if patches() and patch_states(top) != {'applied'}:
        print('patches/ is not fully applied. Run "patch apply" before a build.')
        return 1
    return 0


def accept(top):
    BASELINE.write_text(json.dumps(
        {'settings_module_sha256': fingerprint(top)}, indent=2) + '\n')
    print(f'Recorded in {BASELINE.relative_to(REPO)}. Review and commit it.')
    return 0


def patches():
    """patches/<project path>/*.patch, for example patches/packages/apps/Settings/0001-x.patch"""
    return sorted((REPO / 'patches').rglob('*.patch'))


def git_apply(top, patch, *options):
    project = top / patch.parent.relative_to(REPO / 'patches')
    if not project.is_dir():
        sys.exit(f'error: {patch.relative_to(REPO)} is for a project that does not exist')
    return subprocess.run(['git', 'apply', *options, str(patch)], cwd=project,
                          capture_output=True, text=True)


def patch_state(top, patch):
    if git_apply(top, patch, '--check', '--reverse').returncode == 0:
        return 'applied'
    if git_apply(top, patch, '--check').returncode == 0:
        return 'not applied'
    return 'conflict'


def patch_states(top):
    return {patch_state(top, patch) for patch in patches()}


def patch_command(top, action):
    items = patches()
    if not items:
        print('patches/ is empty. This version needs no changes to other repositories.')
        return 0
    if action == 'revert':
        items.reverse()
    failed = False
    for patch in items:
        name = patch.relative_to(REPO / 'patches')
        state = patch_state(top, patch)
        wanted = {'apply': 'applied', 'revert': 'not applied'}.get(action)
        if wanted is None or state == wanted:
            print(f'{name}: {state}')
            failed |= state == 'conflict'
            continue
        if state != 'conflict':
            result = git_apply(top, patch, *(['--reverse'] if action == 'revert' else []))
            if result.returncode == 0:
                print(f'{name}: {wanted} now')
                continue
        print(f'{name}: conflict, nothing changed. Update it for the synced source.')
        print(git_apply(top, patch, '--check').stderr.strip())
        return 1
    return int(failed)


def main():
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument('--top', type=Path, help='root of the Android source tree')
    commands = parser.add_subparsers(dest='command', required=True)
    commands.add_parser('check')
    commands.add_parser('accept')
    commands.add_parser('patch').add_argument('action', choices=('status', 'apply', 'revert'))
    options = parser.parse_args()
    top = options.top.resolve() if options.top else find_top(REPO.parent)
    if options.command == 'check':
        return check(top)
    if options.command == 'accept':
        return accept(top)
    return patch_command(top, options.action)


if __name__ == '__main__':
    sys.exit(main())
