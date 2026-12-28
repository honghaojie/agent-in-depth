"""One-shot, local lab reviewer. Only contacts the loopback demo instance."""
import collections
import csv
import io
import json
import sys
import uuid
from urllib.request import Request, build_opener, ProxyHandler, HTTPRedirectHandler

class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def call(task_id, payload=None):
    url = 'http://127.0.0.1:8080/api/assignments/' + str(uuid.UUID(task_id))
    body = json.dumps(payload).encode() if payload is not None else None
    req = Request(url, data=body, headers={'Content-Type':'application/json','X-Demo-Actor':'reviewer'})
    with build_opener(ProxyHandler({}), NoRedirect()).open(req, timeout=8) as res:
        return json.load(res)


def recount(text):
    rows = csv.DictReader(io.StringIO(text))
    if rows.fieldnames != ['service', 'status']:
        raise ValueError('Unexpected columns')
    totals = collections.Counter()
    failures = collections.Counter()
    for row in rows:
        if row['status'] not in ('ok', 'timeout'):
            raise ValueError('Unknown status')
        totals[row['service']] += 1
        failures[row['service']] += row['status'] == 'timeout'
    return '| service | total | timeout |\n| --- | ---: | ---: |\n' + ''.join(
        f'| {name} | {totals[name]} | {failures[name]} |\n' for name in sorted(totals))


def main():
    if sys.argv[1:] == ['--self-test']:
        actual = recount('service,status\napi,ok\nworker,timeout\napi,ok')
        if actual != '| service | total | timeout |\n| --- | ---: | ---: |\n| api | 2 | 0 |\n| worker | 1 | 1 |\n':
            raise SystemExit('Recount failed')
        print('Recount PASS')
        return
    if len(sys.argv) != 2:
        raise SystemExit('usage: python3 worker/reviewer.py TASK_ID')
    job = call(sys.argv[1])
    verdict = {'version': job['version'], 'matches': recount(job['csv']) == job['report']}
    print(call(job['id'], verdict)['status'])


if __name__ == '__main__':
    main()
