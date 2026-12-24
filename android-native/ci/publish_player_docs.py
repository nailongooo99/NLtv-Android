"""Publish reviewed player chapters from a CI docs build, preserving unrelated live pages."""
import argparse
import hashlib
import os
from pathlib import Path
import shutil
import tempfile


def digest(path):
    return hashlib.sha256(path.read_bytes()).digest()


def atomic_copy(source, target):
    target.parent.mkdir(parents=True, exist_ok=True)
    fd, name = tempfile.mkstemp(prefix='.opencm-doc-', dir=target.parent)
    try:
        with os.fdopen(fd, 'wb') as stream, source.open('rb') as input_file:
            shutil.copyfileobj(input_file, stream)
            os.fchmod(stream.fileno(), 0o644)
        os.replace(name, target)
    finally:
        Path(name).unlink(missing_ok=True)


def publish(source, target, chapters=('guide-bilibili-lyrics-api', 'guide-lyrics-api')):
    allowed = {'guide-bilibili-lyrics-api', 'guide-lyrics-api', 'guide-bilibili-api'}
    if not chapters or any(chapter not in allowed for chapter in chapters):
        raise ValueError('Unsupported documentation chapter')
    pages = [source / 'reference' / chapter / 'index.html' for chapter in chapters]
    if not all(page.is_file() and not page.is_symlink() for page in pages):
        raise ValueError('CI build does not contain all player chapters')
    resources = list((source / 'assets').rglob('*')) + list(source.glob('search-index*.json'))
    for resource in resources:
        if resource.is_symlink():
            raise ValueError('Unexpected symlink in documentation artifact')
        if resource.is_file():
            existing = target / resource.relative_to(source)
            if existing.exists() and digest(existing) != digest(resource):
                raise ValueError('A fingerprinted resource conflicts with the live documentation')
    for resource in resources:
        if resource.is_file():
            existing = target / resource.relative_to(source)
            if not existing.exists():
                atomic_copy(resource, existing)
    for page in pages:
        atomic_copy(page, target / page.relative_to(source))
    print('Published selected chapters and immutable assets; other live indexes/pages preserved')


if __name__ == '__main__':
    parser = argparse.ArgumentParser()
    parser.add_argument('source', type=Path)
    parser.add_argument('--target', required=True, type=Path)
    parser.add_argument('--chapter', action='append', choices=['guide-bilibili-lyrics-api', 'guide-lyrics-api', 'guide-bilibili-api'])
    args = parser.parse_args()
    publish(args.source, args.target, tuple(args.chapter) if args.chapter else ('guide-bilibili-lyrics-api', 'guide-lyrics-api'))
