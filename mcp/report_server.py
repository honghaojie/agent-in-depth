"""A local stdio MCP subset. No filesystem tools, network access or credentials."""
import json
import re
import sys
from collections import Counter

VERSION = '2025-06-18'
TOOL = {'name': 'count_timeouts', 'description': 'Count every CSV data row per service, including duplicates.',
        'inputSchema': {'type': 'object', 'properties': {'csv': {'type': 'string', 'maxLength': 32768}},
                        'required': ['csv'], 'additionalProperties': False}}


def count(text):
    if not isinstance(text, str) or len(text) > 32768:
        raise ValueError()
    lines = text.replace('\r\n', '\n').removesuffix('\n').split('\n')
    if not 2 <= len(lines) <= 1001 or lines[0] != 'service,status':
        raise ValueError()
    totals, errors = Counter(), Counter()
    for line in lines[1:]:
        if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9._-]{0,63},(?:ok|timeout)', line):
            raise ValueError()
        service, status = line.split(',')
        totals[service] += 1
        errors[service] += status == 'timeout'
    return [{'service': name, 'total': totals[name], 'timeout': errors[name]} for name in sorted(totals)]


def error(req_id, code, message):
    return {'jsonrpc': '2.0', 'id': req_id, 'error': {'code': code, 'message': message}}


class Session:
    phase = 'new'

    def handle(self, req):
        if not isinstance(req, dict) or req.get('jsonrpc') != '2.0' or not isinstance(req.get('method'), str):
            return error(None, -32600, 'Invalid request')
        method, params = req['method'], req.get('params', {})
        if 'id' not in req:
            if method == 'notifications/initialized' and self.phase == 'accepted':
                self.phase = 'ready'
            return None
        rid = req['id']
        if type(rid) not in (str, int):
            return error(None, -32600, 'Invalid ID')
        if not isinstance(params, dict):
            return error(rid, -32602, 'Invalid params')
        if method == 'initialize' and self.phase == 'new':
            if not isinstance(params.get('protocolVersion'), str):
                return error(rid, -32602, 'Protocol version required')
            self.phase = 'accepted'
            result = {'protocolVersion': VERSION, 'capabilities': {'tools': {}},
                      'serverInfo': {'name': 'thread-zero-reports', 'version': '0.1.0'}}
        elif method == 'ping':
            result = {}
        elif self.phase != 'ready':
            return error(rid, -32002, 'Not initialized')
        elif method == 'tools/list':
            result = {'tools': [TOOL]}
        elif method == 'tools/call':
            args = params.get('arguments')
            if params.get('name') != TOOL['name'] or not isinstance(args, dict) or set(args) != {'csv'}:
                return error(rid, -32602, 'Invalid tool or arguments')
            try:
                text = json.dumps(count(args['csv']), ensure_ascii=False)
                result = {'content': [{'type': 'text', 'text': text}], 'isError': False}
            except ValueError:
                result = {'content': [{'type': 'text', 'text': 'Invalid two-column CSV'}], 'isError': True}
        else:
            return error(rid, -32601, 'Unknown method')
        return {'jsonrpc': '2.0', 'id': rid, 'result': result}


if __name__ == '__main__':
    session = Session()
    for line in sys.stdin.buffer:
        try:
            answer = session.handle(json.loads(line))
        except (ValueError, RecursionError):
            answer = error(None, -32700, 'Invalid JSON')
        if answer is not None:
            print(json.dumps(answer), flush=True)
