"""Guard repository paths and dispose only of known, unchanged outputs."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile


MANIFEST = '.ehviewer-generated.json'
PROGRESS = 'progress.json'
GENERATED = (frozenset(('catalog.json',)), frozenset(('review.html', 'order.json')))


def check_paths(*paths):
    """Check before opening SQLite (even read-only WAL access may create a sidecar)."""
    repos = {}
    for path in paths:
        path = Path(path).absolute()
        if '..' in path.parts:
            raise ValueError('use a direct private path without ..')
        for parent in (path, *path.parents):
            if parent.is_symlink() or getattr(parent, 'is_junction', lambda: False)():
                raise ValueError('private paths cannot contain links or junctions')
            if (parent / '.git').exists():
                name = path.relative_to(parent)
                if len(name.parts) < 4 or name.parts[:2] != ('.private', 'ehviewer-organize'):
                    raise ValueError('use .private/ehviewer-organize/<timestamp>/ inside Git')
                repos.setdefault(parent, set()).add(name.as_posix())
                break
    for root, names in repos.items():
        def git(*args, data=None):
            result = subprocess.run(['git', '-C', str(root), *args], input=data, capture_output=True)
            if result.returncode:
                raise ValueError('cannot verify ignored, untracked private paths')
            return result.stdout
        expected = {s.encode('utf-8') for s in names}
        ignored = git('check-ignore', '-z', '--stdin', data=b'\0'.join(expected) + b'\0')
        if set(ignored.split(b'\0')) - {b''} != expected or git('ls-files', '-z', '--', '.private'):
            raise ValueError('private paths must be ignored and untracked')


def digest(data):
    return hashlib.sha256(data).hexdigest()


def file_digest(path):
    with path.open('rb') as stream:
        h = hashlib.sha256()
        for chunk in iter(lambda: stream.read(65536), b''):
            h.update(chunk)
        return h.hexdigest()


def atomic_save(path, data):
    """A failed write leaves the last complete checkpoint usable."""
    f = tempfile.NamedTemporaryFile(dir=path.parent, prefix='.ehviewer-', suffix='.tmp', delete=False)
    tmp = Path(f.name)
    try:
        with f:
            f.write(data)
            f.flush()
            os.fsync(f.fileno())
        os.replace(tmp, path)
    finally:
        tmp.unlink(missing_ok=True)


def write_outputs(folder, outputs):
    """Register expendable files, rolling back only files we just created."""
    if set(outputs) not in GENERATED:
        raise ValueError('unrecognized output set')
    folder.mkdir(parents=True, exist_ok=True)
    created = []
    try:
        files = {}
        for name, text in outputs.items():
            path = folder / name
            with path.open('x', encoding='utf-8') as f:
                created.append(path)
                f.write(text)
            files[name] = file_digest(path)
        with (folder / MANIFEST).open('x', encoding='utf-8') as f:
            created.append(folder / MANIFEST)
            json.dump(dict(format='ehviewer-generated-v1', files=files), f)
    except BaseException:
        for path in reversed(created):
            path.unlink(missing_ok=True)
        raise


def cleanup(folder, finish, validate_progress):
    """Dry-run unless explicitly finishing this exact output directory."""
    marker = folder / MANIFEST
    check_paths(marker)
    data = json.loads(marker.read_text('utf-8'))
    files = data['files']
    if data['format'] != 'ehviewer-generated-v1' or not isinstance(files, dict) or set(files) not in GENERATED:
        raise ValueError('unrecognized output set')
    targets = [folder / name for name in files]
    progress = folder / PROGRESS
    has_progress = 'catalog.json' in files and progress.exists()
    if has_progress:
        targets.append(progress)
    check_paths(*targets)
    for name, expected in files.items():
        if file_digest(folder / name) != expected:
            raise ValueError('generated output modified, refusing cleanup')
    if has_progress:
        validate_progress(progress, folder / 'catalog.json')
    if finish:
        for path in reversed(targets):
            path.unlink()
        marker.unlink()
    return dict(removed=finish, files=[p.name for p in targets] + [MANIFEST])
