import json
from pathlib import Path
import subprocess
import sys
import unittest


class ProtocolTest(unittest.TestCase):
    def test_session(self):
        sample = 'service,status\napi,ok\nworker,timeout\napi,ok'
        init = {'protocolVersion':'2025-06-18', 'clientInfo':{'name':'test','version':'1'}, 'capabilities':{}}
        calls = [('tools/list', {}), ('initialize', init), ('notifications/initialized', {}), ('tools/list', {}),
                 ('tools/call', {'name':'count_timeouts','arguments':{'csv':sample}}),
                 ('tools/call', {'name':'count_timeouts','arguments':{'csv':'bad'}}),
                 ('tools/call', {'name':'other','arguments':{}})]
        inputs = []
        for number, (method, params) in enumerate(calls):
            msg = {'jsonrpc':'2.0','method':method,'params':params}
            if not method.startswith('notifications/'):
                msg['id'] = number
            inputs.append(json.dumps(msg))
        output = subprocess.run([sys.executable, str(Path(__file__).with_name('report_server.py'))],
                                text=True, input='\n'.join(inputs)+'\n', capture_output=True, check=True, timeout=5)
        rows = list(map(json.loads, output.stdout.splitlines()))
        self.assertEqual([x['id'] for x in rows], [0,1,3,4,5,6])
        self.assertEqual(rows[0]['error']['code'], -32002)
        self.assertEqual(rows[1]['result']['protocolVersion'], '2025-06-18')
        self.assertEqual(rows[2]['result']['tools'][0]['name'], 'count_timeouts')
        self.assertEqual(json.loads(rows[3]['result']['content'][0]['text']),
                         [{'service':'api','total':2,'timeout':0},{'service':'worker','total':1,'timeout':1}])
        self.assertTrue(rows[4]['result']['isError'])
        self.assertEqual(rows[5]['error']['code'], -32602)


if __name__ == '__main__':
    unittest.main()
