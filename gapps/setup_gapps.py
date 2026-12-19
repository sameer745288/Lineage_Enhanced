#!/usr/bin/env python3
#
# SPDX-FileCopyrightText: 2026 sameer745288
# SPDX-License-Identifier: Apache-2.0
#
"""Build-time BiTGApps Core integration for Android 17, arm64.

  import ZIP          create gapps/prebuilts from the ZIP that coverage.json names
  import ZIP --update accept another ZIP, for a newer release, and rewrite coverage.json
  inventory ZIP       list the content of a ZIP, change nothing
  check               verify gapps/prebuilts, and the privileged permissions after a build

Every installable archive of the CORE ZIP is imported except eUICC/eSIM parts. This is not the
official recovery installer. Only gapps/ changes. The Google files in gapps/prebuilts are
proprietary and ignored by Git: never commit or distribute them.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import re
import shutil
import subprocess
import tarfile
import tempfile
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path, PurePosixPath

GAPPS = Path(__file__).resolve().parent
TOP = GAPPS.parents[2]
PREBUILTS = GAPPS / 'prebuilts'
COVERAGE = GAPPS / 'coverage.json'
MAKE_PATH = 'vendor/Lineage_Enhanced/gapps/prebuilts'

ZIP_NAME = re.compile(r'BiTGApps-arm64-17\.0\.0-\d{8}-\d{6}-CORE\.zip')

CORE_REQUIRED = {
    'ConfigUpdater', 'GoogleExtServices', 'GoogleServicesFramework',
    'Phonesky', 'PrebuiltGmsCore', 'SetupWizardPrebuilt',
}
TOP_ARCHIVES = {
    'Sysconfig': 'etc/sysconfig',
    'Default': 'etc/default-permissions',
    'Permissions': 'etc/permissions',
    'Preferred': 'etc/preferred-apps',
    'Certificate': 'etc/security/fsverity',
}
# Don't match plain UICC, SIM, RIL or IMS: those support physical SIM.
ESIM = re.compile(r'(?i:euicc|e[-_]?sim|embedded[-_ ]?(?:sim|subscription))')
FILE_EXTS = {'.xml', '.prop', '.conf', '.rc', '.txt', '.json', '.mk'}
# The official installer uses this one only up to Android 9.
SKIPPED_FILES = {'etc/default-permissions/bitgapps-permissions-q.xml'}
MAX_TOTAL = 2 * 1024**3
MAX_ENTRY = 800 * 1024**2
ET.register_namespace('android', 'http://schemas.android.com/apk/res/android')


def die(msg):
    raise SystemExit('ERROR: ' + msg)


def checked_rel(name):
    if '\\' in name or not name or '\x00' in name:
        die(f'Invalid archive pathname: {name!r}')
    p = PurePosixPath(name)
    if p.is_absolute() or '..' in p.parts or not p.parts:
        die(f'Unsafe archive pathname: {name!r}')
    return Path(*[x for x in p.parts if x not in ('', '.')])


def safe_name(name):
    if not re.fullmatch(r'[A-Za-z0-9_.+-]+', name):
        die(f'Unexpected module filename/name: {name!r}')
    return name


def is_esim(text):
    return bool(ESIM.search(str(text)))


def classify_archive(name):
    """One installation destination per ZIP tar payload; unknown = hard failure."""
    p = checked_rel(name)
    a = p.parts
    if len(a) == 3 and a[0] == 'tar' and a[2].endswith('.tar.xz'):
        mod = a[2][:-7]
        if a[1] == 'core':
            return ('priv-app', mod)
        if a[1] == 'etc':
            return ('app', mod)
        if a[1] == 'overlay':
            return ('overlay', mod)
        if a[1] == 'framework':
            return ('framework', mod)
    if len(a) == 2 and a[0] == 'tar' and a[1].endswith('.tar.xz'):
        stem = a[1][:-7]
        if stem in TOP_ARCHIVES:
            return (TOP_ARCHIVES[stem], '')
    return None


def archive_inventory(zip_path):
    if not zip_path.is_file():
        die(f'ZIP not found: {zip_path}')
    with zipfile.ZipFile(zip_path) as z:
        bad = z.testzip()
        if bad:
            die(f'Bad ZIP checksum: {bad}')
        names = z.namelist()
        if len(names) != len(set(names)):
            die('Duplicate ZIP entries; refusing ambiguous archive')
        payloads = sorted(n for n in names if n.startswith('tar/') and n.endswith('.tar.xz'))
        if not payloads:
            die('No tar/*.tar.xz payloads found; wrong ZIP?')
        mapping, omitted = {}, []
        for p in payloads:
            if is_esim(p):
                omitted.append(p)
            else:
                parsed = classify_archive(p)
                if parsed is None:
                    die('Unrecognized installable payload (not silently omitted): ' + p)
                mapping[p] = parsed
        mods = {n for n, (partition, _) in mapping.items() if partition == 'priv-app'}
        found = {mapping[n][1] for n in mods}
        missing = sorted(CORE_REQUIRED - found)
        if missing:
            die('Required Android 17 Core APK archive(s) missing: ' + ', '.join(missing))
        ignored_zip_entries = len(names) - len(payloads)
        return mapping, omitted, ignored_zip_entries


def strip_esim_from_xml(path):
    """Remove only eSIM-labeled XML elements; never flatten unrelated content."""
    data = path.read_bytes()
    if not ESIM.search(data.decode('utf-8', 'ignore')):
        return False
    try:
        tree = ET.parse(path)
    except ET.ParseError as ex:
        die(f'XML containing eSIM marker is malformed: {path}: {ex}')
    root = tree.getroot()
    if any(is_esim(x) for x in root.attrib.values()):
        return 'drop'
    changed = False
    def visit(parent):
        nonlocal changed
        for child in list(parent):
            if any(is_esim(v) for v in child.attrib.values()):
                parent.remove(child)
                changed = True
            else:
                visit(child)
    visit(root)
    if changed:
        ET.indent(tree, space='    ')
        tree.write(path, encoding='utf-8',
                   xml_declaration=data.lstrip().startswith(b'<?xml'))
    return changed


def scrub_content(path):
    if path.suffix == '.xml':
        return strip_esim_from_xml(path)
    if path.suffix not in FILE_EXTS:
        return False
    try:
        text = path.read_text('utf-8')
    except UnicodeDecodeError:
        die(f'Unable to inspect eSIM text file: {path}')
    if not is_esim(text):
        return False
    out, changed = [], False
    for line in text.splitlines(keepends=True):
        if not is_esim(line):
            out.append(line)
        elif line.lstrip().startswith(('#', '//')):
            out.append(line)
        elif re.fullmatch(r'\s*[-.\w]+\s*=\s*[^\s]+\s*\n?', line):
            changed = True
        else:
            die('Complex eSIM reference needs manual review, refusing to discard line: '
                + str(path) + ': ' + line.strip()[:150])
    if changed:
        path.write_text(''.join(out), encoding='utf-8')
    return changed


def remove_one_root(path, expected):
    """Avoid source-directory duplication in the installed path."""
    parts = path.parts
    if len(parts) > 1 and (parts[0].casefold() == expected.casefold()):
        return Path(*parts[1:])
    return path


def normalize_copy_path(path, dest):
    """Strip a redundant leading directory such as etc/ or framework/."""
    parts = path.parts
    target_parts = Path(dest).parts
    if len(parts) > len(target_parts) and parts[:len(target_parts)] == target_parts:
        return Path(*parts[len(target_parts):])
    if len(parts) > 1 and parts[0] == target_parts[-1]:
        return Path(*parts[1:])
    if len(parts) > 1 and parts[0] in ('product', 'system', 'system_ext'):
        die(f'Archive has its own partition prefix: {path}; review manually')
    return path


def scan_generated_euicc(root):
    hits = []
    pre = root
    if not pre.is_dir():
        return ['prebuilts/ missing']
    for p in sorted(pre.rglob('*')):
        if p.is_symlink():
            hits.append('symlink: ' + str(p))
            continue
        if not p.is_file() or p.parent == pre:
            continue
        if is_esim(p.relative_to(pre)):
            hits.append('eSIM filename: ' + str(p.relative_to(pre)))
        if p.suffix not in FILE_EXTS or p.stat().st_size > 4_000_000:
            continue
        try:
            body = p.read_text('utf-8')
        except UnicodeDecodeError:
            continue
        if p.suffix == '.xml':
            body = re.sub(r'<!--.*?-->', '', body, flags=re.S)
        for i, line in enumerate(body.splitlines(), 1):
            if is_esim(line) and not line.lstrip().startswith(('#', '//')):
                hits.append(f'{p.relative_to(pre)}:{i}: {line[:130]}')
    return hits

def sha256(path):
    with path.open('rb') as f:
        return hashlib.file_digest(f, 'sha256').hexdigest()


def fix_library_path(path):
    """The jars install to /product, as the official installer does on such devices."""
    if path.parent.name == 'permissions':
        data = path.read_bytes()
        fixed = data.replace(b'"/system/framework/', b'"/product/framework/')
        if fixed != data:
            path.write_bytes(fixed)


def app_module(name, path, privileged):
    return f"""android_app_import {{
    name: "{name}",
    apk: "{path}",
    filename: "{Path(path).name}",
    product_specific: true,
    privileged: {str(privileged).lower()},
    presigned: true,
    preprocessed: true,
    dex_preopt: {{
        enabled: false,
    }},
}}
"""


def overlay_module(name, path):
    return f"""prebuilt_overlay {{
    name: "{name}",
    src: "{path}",
    filename: "{Path(path).name}",
    product_specific: true,
}}
"""


def make_list(variable, values):
    return f'{variable} += \\\n' + ' \\\n'.join('    ' + value for value in sorted(values)) + '\n'


def generate(zip_path, archives, excluded):
    stage = Path(tempfile.mkdtemp(dir=GAPPS, prefix='.stage-'))
    try:
        modules, overlay_apks, copies, skipped = [], [], [], []
        included_entries, removed_elements, deleted_files = [], [], []
        seen_install = set()
        extracted_bytes = 0
        with zipfile.ZipFile(zip_path) as z:
            for archive, (part, app) in sorted(archives.items()):
                extracted = []
                apk_count = 0
                module = safe_name('BiTGApps_' + app) if part in ('app', 'priv-app') else None
                with z.open(archive) as f:
                    with tarfile.open(fileobj=f, mode='r|xz') as tf:
                        for member in tf:
                            if member.isdir():
                                continue
                            if not member.isfile() or member.issym() or member.islnk():
                                die(f'Unsafe nonregular tar member: {archive}/{member.name}')
                            if member.size > MAX_ENTRY:
                                die(f'Unexpected huge file: {archive}/{member.name}')
                            source_rel = checked_rel(member.name)
                            if is_esim(source_rel):
                                deleted_files.append(archive + '/' + str(source_rel))
                                continue
                            if part in ('app', 'priv-app'):
                                source_rel = remove_one_root(source_rel, app)
                                dest_rel = Path(part, module) / source_rel
                            elif part == 'overlay':
                                source_rel = remove_one_root(source_rel, app)
                                dest_rel = Path('overlay') / source_rel
                            elif part == 'framework':
                                source_rel = remove_one_root(source_rel, app)
                                dest_rel = Path('framework') / normalize_copy_path(source_rel, 'framework')
                            else:
                                dest_rel = Path(part) / normalize_copy_path(source_rel, part)
                            if dest_rel.as_posix() in SKIPPED_FILES:
                                skipped.append(dest_rel.as_posix())
                                continue
                            if dest_rel in seen_install:
                                die(f'Duplicate install destination: {dest_rel}')
                            seen_install.add(dest_rel)
                            file_path = stage / dest_rel
                            file_path.parent.mkdir(parents=True, exist_ok=True)
                            src = tf.extractfile(member)
                            if src is None:
                                die(f'Cannot extract {archive}/{member.name}')
                            with src, file_path.open('wb') as out:
                                shutil.copyfileobj(src, out, length=1024*1024)
                            extracted_bytes += file_path.stat().st_size
                            if extracted_bytes > MAX_TOTAL:
                                die('Extracted payload exceeds 2GiB maximum')
                            fix_library_path(file_path)
                            removed = scrub_content(file_path)
                            if removed == 'drop':
                                file_path.unlink()
                                deleted_files.append(archive + '/' + member.name)
                                seen_install.remove(dest_rel)
                                continue
                            if removed:
                                removed_elements.append(archive + '/' + member.name)
                            extracted.append(dest_rel.as_posix())
                            if part in ('app', 'priv-app') and file_path.suffix.lower() == '.apk':
                                apk_count += 1
                                modules.append((module, dest_rel.as_posix(), part == 'priv-app'))
                            elif part == 'overlay' and file_path.suffix.lower() == '.apk':
                                overlay_apks.append(dest_rel.as_posix())
                            elif file_path.suffix.lower() == '.apk':
                                die(f'APK in unexpected partition {part}: {archive}/{member.name}')
                            else:
                                # Standalone file: place it in the same installed directory.
                                copies.append((dest_rel.as_posix(), dest_rel.as_posix()))
                if part in ('app', 'priv-app') and apk_count != 1:
                    die(f'{archive}: expected exactly one APK, found {apk_count}; '
                        'needs manual review rather than silently skipping APKs')
                if part == 'overlay' and not extracted:
                    die(f'{archive}: no installable overlay files')
                if part in ('app', 'priv-app') and not extracted:
                    die(f'{archive}: no files extracted')
                included_entries.append({'archive': archive, 'files': extracted})
                print(f'  included {archive}: {len(extracted)} file(s)')
        names = [module for module, _, _ in modules]
        if len(names) != len(set(names)):
            die('Duplicate app module names')
        blueprint = ['// Generated by gapps/setup_gapps.py.\n']
        blueprint += [app_module(*module) for module in modules]
        for path in overlay_apks:
            name = safe_name('BiTGApps_' + Path(path).stem)
            names.append(name)
            blueprint.append(overlay_module(name, path))
        (stage / 'Android.bp').write_text('\n'.join(blueprint))
        (stage / 'files.mk').write_text(
            '# Generated by gapps/setup_gapps.py.\n' + make_list('PRODUCT_PACKAGES', names) + '\n'
            + make_list('PRODUCT_COPY_FILES', [
                f'{MAKE_PATH}/{src}:$(TARGET_COPY_OUT_PRODUCT)/{dst}' for src, dst in copies]))
        hits = scan_generated_euicc(stage)
        if hits:
            die('eSIM references remain:\n' + '\n'.join(hits[:40]))
        files = sorted(p for p in stage.rglob('*') if p.is_file())
        coverage = {
            'zip_file': zip_path.name,
            'zip_sha256': sha256(zip_path),
            'imported_archives': included_entries,
            'excluded_euicc_archives': excluded,
            'excluded_euicc_files': deleted_files,
            'scrubbed_euicc_xml_or_properties': removed_elements,
            'skipped_files': skipped,
            'modules': sorted(names),
            'files': {p.relative_to(stage).as_posix(): sha256(p) for p in files},
        }
        return stage, coverage
    except BaseException:
        shutil.rmtree(stage, ignore_errors=True)
        raise


def import_zip(zip_path, update):
    if not ZIP_NAME.fullmatch(zip_path.name):
        die(f'{zip_path.name} is not an Android 17 arm64 CORE ZIP')
    archives, excluded, _ = archive_inventory(zip_path)
    if COVERAGE.exists() and not update:
        expected = json.loads(COVERAGE.read_text())
        if sha256(zip_path) != expected['zip_sha256']:
            die(f'This is not the recorded ZIP ({expected["zip_file"]}). '
                'Use --update to switch to it.')
    stage, coverage = generate(zip_path, archives, excluded)
    # Only generated files are in there, and the ZIP recreates them. A backup inside the source
    # tree would define every module twice.
    if PREBUILTS.exists():
        shutil.rmtree(PREBUILTS)
    stage.chmod(0o755)
    stage.rename(PREBUILTS)
    COVERAGE.write_text(json.dumps(coverage, indent=2) + '\n')
    print(f'Imported {len(coverage["modules"])} modules from {zip_path.name}')


def manifest_permissions(aapt2, apk):
    """Package, requested permissions, and declared permissions with their protection level."""
    text = subprocess.run([aapt2, 'dump', 'xmltree', '--file', 'AndroidManifest.xml', apk],
                          capture_output=True, text=True, check=True).stdout
    package = re.search(r'A: package="([^"]+)"', text).group(1)
    requested, declared = set(), {}
    for tag, attributes in re.findall(
            r'E: (uses-permission(?:-sdk-23)?|permission) \(line=\d+\)\n((?:\s+A: .*\n)*)', text):
        values = {key: value.strip('"') for key, value in re.findall(
            r'android:(\w+)\(0x\w+\)=("[^"\n]*"|\S+)', attributes)}
        if tag == 'permission':
            declared[values['name']] = values.get('protectionLevel', '0')
        else:
            requested.add(values['name'])
    return package, requested, declared


def check_permissions():
    """Android stops booting when a privileged app requests an unlisted platform permission."""
    aapt2 = TOP / 'out/host/linux-x86/bin/aapt2'
    framework = (TOP / 'out/soong/.intermediates/frameworks/base/core/res/framework-res'
                 / 'android_common/package-res.apk')
    if not aapt2.exists() or not framework.exists():
        print('NOT CHECKED: privileged permissions. Run this again after a first build.')
        return
    declared = manifest_permissions(aapt2, framework)[2]
    privileged = {name for name, level in declared.items()
                  if level.startswith('0x') and int(level, 16) & 0x10}
    if not privileged:
        die('Cannot read the privileged permissions of the framework')
    listed = {}
    for path in [*(PREBUILTS / 'etc/permissions').glob('*.xml'),
                 *(GAPPS / 'permissions').glob('*.xml')]:
        for element in ET.parse(path).getroot().iter('privapp-permissions'):
            listed.setdefault(element.get('package'), set()).update(
                child.get('name') for child in element)
    missing = []
    for apk in sorted((PREBUILTS / 'priv-app').rglob('*.apk')):
        package, requested, _ = manifest_permissions(aapt2, apk)
        missing += [f'{package}: {name}' for name in
                    sorted(requested & privileged - listed.get(package, set()))]
    if missing:
        die('The ROM would not boot. Allow or deny these in '
            'gapps/permissions/privapp-permissions-gapps.xml:\n  ' + '\n  '.join(missing))
    print('PASS: every privileged permission is allowed or denied')


def check():
    if not PREBUILTS.is_dir():
        die('gapps/prebuilts is missing. Run "import" first.')
    expected = json.loads(COVERAGE.read_text())['files']
    found = {p.relative_to(PREBUILTS).as_posix() for p in PREBUILTS.rglob('*') if p.is_file()}
    changed = sorted(found ^ expected.keys()) + sorted(
        name for name in found & expected.keys() if sha256(PREBUILTS / name) != expected[name])
    if changed:
        die('gapps/prebuilts differs from coverage.json, import again:\n  '
            + '\n  '.join(changed[:20]))
    print(f'PASS: {len(found)} files match coverage.json')
    check_permissions()


def main():
    parser = argparse.ArgumentParser(
        description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    commands = parser.add_subparsers(dest='command', required=True)
    importer = commands.add_parser('import')
    importer.add_argument('zip', type=Path)
    importer.add_argument('--update', action='store_true')
    commands.add_parser('inventory').add_argument('zip', type=Path)
    commands.add_parser('check')
    options = parser.parse_args()
    if options.command == 'inventory':
        archives, excluded, _ = archive_inventory(options.zip.expanduser())
        for name, (where, app) in archives.items():
            print(f'{name} -> product/{where}' + (f' ({app})' if app else ''))
        for name in excluded:
            print(f'{name}: excluded, eUICC')
        return
    if options.command == 'import':
        import_zip(options.zip.expanduser().resolve(), options.update)
    check()


if __name__ == '__main__':
    main()
