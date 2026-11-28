#!/usr/bin/env python3
"""Live measurement API -> outbox -> RabbitMQ -> analysis database smoke test."""

import argparse
import datetime as dt
import json
import time
import urllib.parse
import urllib.request
import uuid


def request(base, path, body=None):
    data = None if body is None else json.dumps(body).encode('utf-8')
    req = urllib.request.Request(
        base.rstrip('/') + path, data=data, headers={'Content-Type': 'application/json'}
    )
    with urllib.request.urlopen(req, timeout=10) as response:
        return json.load(response)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--measurements', default='http://localhost:8081')
    parser.add_argument('--analyses', default='http://localhost:8082')
    args = parser.parse_args()
    match_id = 'smoke-' + uuid.uuid4().hex[:12]
    expected = {}
    cases = [
        ('HOME_STAND', 80, 'NORMAL_PLAY'),
        ('HOME_STAND', 100, 'HOME_CORNER'),
        ('AWAY_STAND', 100, 'AWAY_CORNER'),
        ('HOME_STAND', 120, 'HOME_GOAL'),
        ('AWAY_STAND', 120, 'AWAY_GOAL'),
    ]
    for position, level, event_type in cases:
        measurement = {
            'deviceId': 'smoke-' + position.lower(),
            'matchId': match_id,
            'homeTeam': 'Red Star',
            'awayTeam': 'Partizan',
            'sensorPosition': position,
            'soundLevel': level,
            'timestamp': dt.datetime.now(dt.timezone.utc).isoformat().replace('+00:00', 'Z'),
        }
        saved = request(args.measurements, '/api/measurements', measurement)
        expected[saved['id']] = (measurement, event_type)

    deadline = time.monotonic() + 30
    while time.monotonic() < deadline:
        rows = request(args.analyses, '/api/analyses?' + urllib.parse.urlencode({'matchId': match_id}))
        by_id = {row['measurementId']: row for row in rows}
        if expected.keys() <= by_id.keys():
            assert len(rows) == len(expected), 'Unexpected duplicate or extra analyses'
            for measurement_id, (measurement, event_type) in expected.items():
                event = by_id[measurement_id]
                assert event['eventType'] == event_type, event
                for key in ('deviceId', 'matchId', 'homeTeam', 'awayTeam', 'sensorPosition', 'soundLevel'):
                    assert event[key] == measurement[key], (key, event)
                assert event['explanation'].startswith('Demo rule:')
            print('PASS: all five simulated event types delivered through RabbitMQ for', match_id)
            return
        time.sleep(.5)
    raise SystemExit('FAIL: analyses not received within 30 seconds. Check service logs, outbox, and broker queues.')


if __name__ == '__main__':
    main()
