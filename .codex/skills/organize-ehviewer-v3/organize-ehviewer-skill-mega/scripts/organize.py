#!/usr/bin/env python3
"""Direct EhViewer grouping and safe copy-only ordering. Python standard library."""
import argparse
from contextlib import contextmanager, closing
import base64
import hashlib
import html
import json
import math
from pathlib import Path
import sqlite3
import sys
import time

from private_files import (MANIFEST, PROGRESS, atomic_save, check_paths, cleanup,
                           digest, write_outputs)
from series_index import SeriesIndex

KINDS = ('main', 'extra', 'collection', 'remaster', 'other')


def require(ok, message):
    if not ok:
        raise ValueError(message)


def pairs(values):
    out = {}
    for k, v in values:
        require(k not in out, 'duplicate JSON key: ' + k)
        out[k] = v
    return out


def read(path):
    def bad(value):
        raise ValueError('non-finite JSON: ' + value)
    raw = sys.stdin.buffer.read().decode('utf-8-sig') if path == '-' else Path(path).read_text('utf-8-sig')
    return json.loads(raw, object_pairs_hook=pairs, parse_constant=bad)


def canonical(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(',', ':'), allow_nan=False)


def write(path, value):
    path = Path(path)
    path.parent.mkdir(parents=True, exist_ok=True)
    with path.open('x', encoding='utf-8') as f:
        f.write(json.dumps(value, ensure_ascii=False, indent=2, allow_nan=False) + '\n')


def integer(x):
    return type(x) is int and 0 < x <= 9007199254740991


def number(x):
    return type(x) in (int, float) and math.isfinite(x) and x >= 0


def normalize(value):
    values = value if isinstance(value, list) else value['items']
    require(isinstance(values, list), 'items must be a list')
    result = []
    for i, row in enumerate(values, 1):
        require(isinstance(row, dict) and integer(row.get('gid')), 'invalid GID')
        item = dict(gid=row['gid'], title=row.get('title'), titleJpn=row.get('titleJpn'), originalPosition=row.get('originalPosition', i))
        require(integer(item['originalPosition']), 'invalid originalPosition')
        require(all(x is None or isinstance(x, str) for x in (item['title'], item['titleJpn'])), 'invalid title')
        result.append(item)
    require(len({x['gid'] for x in result}) == len(result), 'duplicate GID')
    require(len({x['originalPosition'] for x in result}) == len(result), 'duplicate originalPosition')
    return sorted(result, key=lambda x: x['originalPosition'])


def catalog_hash(items):
    values = [{k: x[k] for k in ('gid', 'title', 'titleJpn')} for x in sorted(items, key=lambda x: x['gid'])]
    return hashlib.sha256(canonical(values).encode()).hexdigest()


def filtered(items, query, previous):
    if previous is not None:
        old = {x['gid']: x for x in normalize(previous)}
        items = [x for x in items if x['gid'] not in old or
                 any(x[k] != old[x['gid']][k] for k in ('title', 'titleJpn'))]
    query = query.casefold().strip()
    if query:
        items = [x for x in items if query in
                 ' '.join(str(x[k] or '') for k in ('gid', 'title', 'titleJpn')).casefold()]
    return items


def title_page(catalog, offset=0, limit=40, max_chars=6000, query='', previous=None):
    items = normalize(catalog)
    return bounded_page(filtered(items, query, previous), len(items), offset, limit, max_chars)


def bounded_page(items, total, offset, limit, max_chars, index=None, scope=None):
    """Bound stdout, including hints and the receipt for the displayed batch."""
    require(type(offset) is int and offset >= 0, 'offset must be nonnegative')
    require(type(limit) is int and 1 <= limit <= 100, 'limit must be 1..100')
    require(type(max_chars) is int and 1000 <= max_chars <= 12000, 'max-chars must be 1000..12000')
    require(offset <= len(items), 'offset exceeds matched count')
    page = dict(totalCount=total, matchedCount=len(items), offset=offset,
                nextOffset=None, items=[])
    if scope is not None:
        page['batchId'] = '0' * 64 if offset < len(items) else None
    for item in items[offset:offset + limit]:
        page['items'].append(dict(item, **index.hint(item['gid'])) if index else item)
        end = offset + len(page['items'])
        page['nextOffset'] = end if end < len(items) else None
        # Windows stdout may write CRLF; reserve both characters.
        if len(canonical(page)) + 2 > max_chars:
            page['items'].pop()
            end -= 1
            page['nextOffset'] = end if end < len(items) else None
            require(page['items'], 'title exceeds page budget at GID ' + str(item['gid']) +
                    '; inspect this record in a local file or increase --max-chars')
            break
    if page.get('batchId'):
        page['batchId'] = fingerprint([scope, offset, [r['gid'] for r in page['items']]])
    return page


def fingerprint(data):
    return digest(canonical(data).encode('utf-8'))


def load_progress(path, items):
    state = read(path)
    checksum = state.pop('checksum', None)
    require(state.get('format') == 'ehviewer-progress-v1' and checksum == fingerprint(state),
            'damaged or unknown checkpoint')
    require(state['scope']['catalog'] == fingerprint(items), 'catalog contents or order changed')
    count, offset = state['matchedCount'], state['reviewedCount']
    require(0 <= offset <= count <= len(items) and state['nextOffset'] == (offset if offset < count else None),
            'invalid checkpoint offset')
    return state


def save_decisions(state, items, decisions):
    """Allow small per-batch updates without losing unrelated series."""
    require(isinstance(decisions, dict), 'expected a groups object')
    series = state['series']
    if 'updateSeries' in decisions:
        updates = decisions['updateSeries']
        require('series' not in decisions and isinstance(updates, list), 'use updateSeries or series')
        by_name = {group['name'].strip(): group for group in series}
        require(len(by_name) == len(series), 'ambiguous names, use a full series list')
        seen = set()
        for group in updates:
            require(isinstance(group, dict) and isinstance(group.get('name'), str), 'series name required')
            name = group['name'].strip()
            require(name not in seen, 'duplicate update name')
            seen.add(name)
            by_name[name] = group
        series = list(by_name.values())
    else:
        require('series' in decisions or 'questions' in decisions, 'missing series or questions')
        series = decisions.get('series', series)
    questions = decisions.get('questions', state['questions'])
    require(isinstance(questions, list) and all(isinstance(q, str) for q in questions),
            'questions must be a list of strings')
    build(items, dict(series=series))
    state.update(series=series, questions=questions)


def reviewed_page(args, items, aliases, previous):
    """Never advance on display. Save decisions and the cursor in a single replace."""
    require(args.offset is None, '--progress controls its own offset')
    require(not args.groups or args.reviewed, '--groups requires --reviewed')
    path = args.catalog.parent / PROGRESS
    require(args.catalog.name == 'catalog.json', 'use catalog --out to prepare a run directory')
    scope = dict(catalog=fingerprint(items), previous=fingerprint(previous) if previous is not None else None,
                 query=args.query, aliases=fingerprint(aliases))
    matches = filtered(items, args.query, previous)
    state = dict(format='ehviewer-progress-v1', scope=scope, reviewedCount=0,
                 matchedCount=len(matches), series=[], questions=[])
    if path.exists():
        state = load_progress(path, items)
        require(state['scope'] == scope and state['matchedCount'] == len(matches),
                'checkpoint filter or aliases changed')
    else:
        require(not args.reviewed, 'no checkpoint, display the first batch before reviewing')
    index = SeriesIndex(items, aliases)

    def current():
        return bounded_page(matches, len(items), state['reviewedCount'], args.limit,
                            args.max_chars, index, scope)

    page = current()
    if args.reviewed:
        require(args.reviewed == page['batchId'], 'stale or incorrect batchId')
        if args.groups:
            save_decisions(state, items, read(args.groups))
        state['reviewedCount'] += len(page['items'])
        state['nextOffset'] = page['nextOffset']
    elif not path.exists():
        state['nextOffset'] = 0 if matches else None
    else:
        return page
    atomic_save(path, canonical(dict(state, checksum=fingerprint(state))).encode('utf-8'))
    return current() if args.reviewed else page


def quote(name):
    return '"' + name.replace('"', '""') + '"'


@contextmanager
def connect(path):
    con = sqlite3.connect(Path(path).resolve().as_uri() + '?mode=ro', uri=True)
    try:
        yield con
    finally:
        con.close()


def snapshot(source, target):
    target = Path(target)
    require(not target.exists(), 'refusing to overwrite snapshot: ' + str(target))
    target.parent.mkdir(parents=True, exist_ok=True)
    with connect(source) as src, closing(sqlite3.connect(target)) as dst:
        src.backup(dst)
        require(dst.execute('PRAGMA integrity_check').fetchone()[0] == 'ok', 'invalid SQLite snapshot')


def db_items(db, writable=False, check=False):
    with connect(db) as con:
        con.execute('BEGIN')
        if check:
            require(con.execute('PRAGMA integrity_check').fetchone()[0] == 'ok', 'invalid SQLite database')
        columns = {x[1].upper(): x[1] for x in con.execute('PRAGMA table_info(DOWNLOADS)')}
        require('GID' in columns and ('TITLE' in columns or 'TITLE_JPN' in columns), 'unsupported DOWNLOADS schema')
        if writable:
            require('TIME' in columns, 'DOWNLOADS.TIME missing')
            require(con.execute('SELECT count(*) FROM DOWNLOADS WHERE typeof(TIME) != \'integer\'').fetchone()[0] == 0, 'TIME must contain integer milliseconds')
        names = [quote(columns[k]) if k in columns else 'NULL' for k in ('GID', 'TITLE', 'TITLE_JPN')]
        order = 'TIME DESC, GID DESC' if 'TIME' in columns else 'GID DESC'
        values = con.execute('SELECT ' + ','.join(names) + ' FROM DOWNLOADS ORDER BY ' + order).fetchall()
    return normalize([dict(gid=g, title=t, titleJpn=j) for g, t, j in values])


def db_digest(db, ignore_time=False):
    def cell(value):
        return {'bytes': base64.b64encode(value).decode()} if isinstance(value, bytes) else value
    with connect(db) as con:
        schema = con.execute('SELECT type,name,tbl_name,sql FROM sqlite_master ORDER BY type,name').fetchall()
        all_data = []
        for table, in con.execute("SELECT name FROM sqlite_master WHERE type='table' ORDER BY name"):
            columns = [x[1] for x in con.execute('PRAGMA table_xinfo(' + quote(table) + ')') if x[6] != 1]
            kept = [c for c in columns if not (ignore_time and table.upper() == 'DOWNLOADS' and c.upper() == 'TIME')]
            rows = [canonical([cell(v) for v in row]) for row in con.execute('SELECT ' + ','.join(map(quote, kept)) + ' FROM ' + quote(table))]
            all_data.append([table, kept, sorted(rows)])
        value = [schema, con.execute('PRAGMA user_version').fetchone(), con.execute('PRAGMA application_id').fetchone(), all_data]
    return hashlib.sha256(canonical(value).encode()).hexdigest()


def validate_plan(catalog, plan, confirmed=False):
    items = normalize(catalog)
    original = {x['gid']: x for x in items}
    require(type(plan.get('formatVersion')) is int and plan['formatVersion'] == 1, 'unsupported plan version')
    require(plan.get('catalogHash') == catalog_hash(items), 'library titles or GIDs changed')
    rows = plan.get('items')
    require(isinstance(rows, list), 'missing plan items')
    require(all(isinstance(r, dict) and integer(r.get('gid')) for r in rows), 'invalid plan GID')
    require(len(rows) == len(original) and {r['gid'] for r in rows} == set(original), 'plan must retain every GID exactly once')
    require(isinstance(plan.get('gidOrder'), list) and all(integer(g) for g in plan['gidOrder']) and plan['gidOrder'] == [r['gid'] for r in rows], 'order does not match items')
    names = {}
    for row in rows:
        require(all(row.get(k) == original[row['gid']][k] for k in ('title', 'titleJpn')), 'original title changed')
        for field in ('seriesId', 'series', 'branch'):
            require(isinstance(row.get(field), str) and row[field].strip(), 'invalid ' + field)
        require(names.get(row['seriesId'], row['series']) == row['series'], 'inconsistent series name')
        names[row['seriesId']] = row['series']
        require(row.get('category') in KINDS, 'invalid category')
        require(row.get('order') is None or number(row['order']), 'invalid chapter order')
        require(row.get('sortOrder') is None or number(row['sortOrder']), 'invalid reading position')
        require(row.get('end') is None or (number(row['end']) and row.get('order') is not None and row['end'] >= row['order']), 'invalid collection range')
    if confirmed:
        require(plan.get('confirmed') is True, 'user-confirmed result required')
    return rows


def build(catalog, groups):
    items = normalize(catalog)
    rows = {x['gid']: dict(x, seriesId='item:' + str(x['gid']), series=x['title'] or x['titleJpn'] or str(x['gid']), category='main', branch='main', order=None, end=None, note='独立保留') for x in items}
    require(isinstance(groups, dict) and isinstance(groups.get('series'), list), 'groups needs a series list')
    assigned = set()
    for i, group in enumerate(groups['series'], 1):
        require(isinstance(group.get('name'), str) and group['name'].strip(), 'series name required')
        require(isinstance(group.get('members'), list) and group['members'], 'series members required')
        for member in group['members']:
            member = {'gid': member} if integer(member) else member
            require(isinstance(member, dict) and integer(member.get('gid')), 'invalid member')
            gid = member['gid']
            require(gid in rows and gid not in assigned, 'unknown or duplicate grouped GID')
            assigned.add(gid)
            rows[gid].update(seriesId='series:' + str(i), series=group['name'].strip(), category=member.get('category', 'main'), branch=member.get('branch', 'main'), order=member.get('order'), end=member.get('end'), sortOrder=member.get('sortOrder'), note=member.get('note', group.get('note', '')))
    grouped = {}
    for row in rows.values():
        grouped.setdefault(row['seriesId'], []).append(row)
    ordered = []
    for values in sorted(grouped.values(), key=lambda rs: min(r['originalPosition'] for r in rs)):
        lanes = {}
        for row in values:
            # A chapter-range collection belongs on the same reading timeline.
            # Unnumbered collections and other editions keep their separate lane.
            kind = 0 if row['category'] == 'main' or (row['category'] == 'collection' and (row['order'] is not None or row.get('sortOrder') is not None)) else KINDS.index(row['category'])
            lanes.setdefault((kind, row['branch']), []).append(row)
        for _, lane in sorted(lanes.items(), key=lambda pair: (pair[0][0], min(r['originalPosition'] for r in pair[1]))):
            lane.sort(key=lambda r: r['originalPosition'])
            def position(row):
                return row.get('sortOrder') if row.get('sortOrder') is not None else row['order']
            # Unknown positions stay in their existing slots, rather than being
            # unconditionally pushed behind every numbered sequel.
            slots = [i for i, row in enumerate(lane) if position(row) is not None]
            known = sorted((lane[i] for i in slots), key=lambda r: (position(r), KINDS.index(r['category']), r['originalPosition']))
            for i, row in zip(slots, known):
                lane[i] = row
            ordered.extend(lane)
    plan = dict(formatVersion=1, catalogHash=catalog_hash(items), confirmed=False, items=ordered, gidOrder=[r['gid'] for r in ordered])
    validate_plan(catalog, plan)
    return plan


def apply(db, catalog, plan, backup, output):
    validate_plan(catalog, plan, confirmed=True)
    require(Path(backup).resolve() != Path(output).resolve(), 'backup and output must differ')
    require(not Path(backup).exists() and not Path(output).exists(), 'refusing to overwrite database files')
    snapshot(db, backup)
    fresh = db_items(backup, writable=True)
    require(catalog_hash(fresh) == plan['catalogHash'], 'fresh library changed; regroup before writing')
    before = db_digest(backup, ignore_time=True)
    snapshot(backup, output)
    stamp = int(time.time() * 1000)
    with closing(sqlite3.connect(output)) as con, con:
        for i, gid in enumerate(plan['gidOrder']):
            require(con.execute('UPDATE DOWNLOADS SET TIME=? WHERE GID=?', (stamp-i*1000, gid)).rowcount == 1, 'GID update mismatch')
    with connect(output) as con:
        require(con.execute('PRAGMA integrity_check').fetchone()[0] == 'ok', 'SQLite integrity failed')
    require(db_digest(output, ignore_time=True) == before, 'non-TIME data or schema changed')
    require([x['gid'] for x in db_items(output)] == plan['gidOrder'], 'database order mismatch')
    return dict(status='passed', itemCount=len(fresh), onlyDownloadsTimeChanged=True, backup=str(backup), output=str(output))


def review_html(plan):
    esc = lambda x: html.escape(str(x or ''), quote=True)
    static = ''.join('<article><b>' + esc(r['title'] or r['titleJpn']) + '</b><p>' + esc(r['titleJpn']) + '</p><p>GID ' + str(r['gid']) + ' · ' + esc(r['series']) + '</p></article>' for r in plan['items'][:50])
    data = json.dumps(plan, ensure_ascii=False, allow_nan=False).replace('<', '\\u003c').replace('>', '\\u003e').replace('&', '\\u0026')
    template = (Path(__file__).resolve().parents[1] / 'assets' / 'review.html').read_text(encoding='utf-8')
    before, after = template.split('@@STATIC@@', 1)
    middle, tail = after.split('@@DATA@@', 1)
    return before + static + middle + data + tail



def parse_args():
    p = argparse.ArgumentParser(description='EhViewer: catalog → review → preview → confirmed copy.')
    sub = p.add_subparsers(dest='command', required=True)
    c = sub.add_parser('catalog', help='read a consistent database or a JSON list')
    src = c.add_mutually_exclusive_group(required=True)
    src.add_argument('--db', type=Path)
    src.add_argument('--json', type=Path)
    t = sub.add_parser('titles', help='bounded reading and resumable review')
    t.add_argument('--previous', type=Path)
    t.add_argument('--query', default='')
    t.add_argument('--progress', action='store_true', help='resume progress.json next to catalog.json')
    t.add_argument('--reviewed', metavar='BATCH_ID', help='commit the batch actually reviewed and get the next')
    t.add_argument('--groups', help='series or updateSeries JSON, file or - for UTF-8 stdin')
    k = sub.add_parser('candidates', help='title clusters or a selected index lookup')
    lookup = k.add_mutually_exclusive_group()
    lookup.add_argument('--gid', type=int)
    for field in ('title', 'author', 'circle'):
        lookup.add_argument('--' + field)
    for cmd in (t, k):
        cmd.add_argument('--aliases', type=Path)
        cmd.add_argument('--offset', type=int)
        cmd.add_argument('--limit', type=int, default=40)
        cmd.add_argument('--max-chars', type=int, default=6000)
    b = sub.add_parser('build', help='generate offline preview')
    b.add_argument('--groups', type=Path, required=True)
    a = sub.add_parser('apply', help='prepare a verified copy, never write to the source')
    a.add_argument('--db', required=True, type=Path)
    a.add_argument('--order', required=True, type=Path)
    for cmd in (t, k, b, a):
        cmd.add_argument('--catalog', required=True, type=Path)
    for cmd in (c, b, a):
        cmd.add_argument('--out', required=True, type=Path)
    v = sub.add_parser('verify')
    v.add_argument('--db', required=True, type=Path)
    v.add_argument('--expected', required=True, type=Path)
    clean = sub.add_parser('cleanup', help='list unchanged generated files in one finished run or preview')
    clean.add_argument('--dir', required=True, type=Path)
    clean.add_argument('--finish', action='store_true', help='remove only the listed generated files')
    return p.parse_args()


def read_page(args):
    items = normalize(read(args.catalog))
    aliases = read(args.aliases) if args.aliases else {}
    if args.command == 'titles':
        previous = read(args.previous) if args.previous else None
        if args.progress:
            return reviewed_page(args, items, aliases, previous)
        require(not args.reviewed and not args.groups, 'use --progress with --reviewed or --groups')
        return bounded_page(filtered(items, args.query, previous), len(items), args.offset or 0,
                            args.limit, args.max_chars, SeriesIndex(items, aliases) if args.aliases else None)

    index = SeriesIndex(items, aliases)
    if args.gid is not None:
        matches = index.candidates(args.gid)
    else:
        matches = next((index.lookup(field + 's', getattr(args, field))
                        for field in ('title', 'author', 'circle') if getattr(args, field) is not None),
                       None)
        if matches is None:
            matches = index.summaries()
    return bounded_page(matches, len(items), args.offset or 0, args.limit, args.max_chars)


def run(args):
    if args.command == 'cleanup':
        def completed(path, catalog):
            progress = load_progress(path, normalize(read(catalog)))
            require(progress['nextOffset'] is None, 'incomplete review, keeping checkpoint')
        return cleanup(args.dir, args.finish, completed)

    outputs = {'catalog': ('catalog.json', MANIFEST), 'build': ('order.json', 'review.html', MANIFEST),
               'apply': ('backup.db', 'sorted.db', 'report.json')}.get(args.command, ())
    paths = [v for k, v in vars(args).items() if isinstance(v, Path) and k != 'out']
    paths.extend(args.out / name for name in outputs)
    if args.command == 'titles' and args.progress:
        paths.append(args.catalog.parent / PROGRESS)
        if args.groups and args.groups != '-':
            paths.append(Path(args.groups))
    check_paths(*paths)
    if args.command in ('titles', 'candidates'):
        return read_page(args)
    if args.command == 'verify':
        with connect(args.db) as con:
            require(con.execute('PRAGMA integrity_check').fetchone()[0] == 'ok', 'SQLite integrity failed')
        require(db_digest(args.db) == db_digest(args.expected), 'database differs from verified sorting copy')
        return dict(status='passed', databaseMatches=True)

    require(not any((args.out / name).exists() for name in outputs), 'use a new output directory')
    if args.command == 'catalog':
        items = db_items(args.db, check=True) if args.db else normalize(read(args.json))
        write_outputs(args.out, {'catalog.json': canonical(dict(items=items)) + '\n'})
        return dict(itemCount=len(items))

    catalog = read(args.catalog)
    if args.command == 'build':
        groups = read(args.groups)
        if args.groups.name == PROGRESS or groups.get('format') == 'ehviewer-progress-v1':
            groups = load_progress(args.groups, normalize(catalog))
            scope = groups['scope']
            require(groups['nextOffset'] is None and not scope['query'] and scope['previous'] is None,
                    'incomplete or filtered review cannot stand for the full library')
        plan = build(catalog, groups)
        write_outputs(args.out, {'order.json': canonical(plan) + '\n', 'review.html': review_html(plan)})
        return dict(itemCount=len(plan['items']), seriesCount=len({r['seriesId'] for r in plan['items']}))

    report = apply(args.db, catalog, read(args.order), args.out / 'backup.db', args.out / 'sorted.db')
    write(args.out / 'report.json', report)
    return report


if __name__ == '__main__':
    sys.stdout.reconfigure(encoding='utf-8')
    try:
        print(canonical(run(parse_args())))
    except (ValueError, OSError, sqlite3.Error, KeyError, TypeError) as error:
        sys.exit(str(error))
