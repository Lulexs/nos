#!/usr/bin/env python3
"""Send synthetic stadium sound readings to the measurement REST API."""

import argparse
import datetime as dt
import itertools
import json
import math
import sys
import time
import urllib.error
import urllib.parse
import urllib.request


def parse_args():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--url', default='http://localhost:8081')
    parser.add_argument('--device-id', default='home-sensor-1')
    parser.add_argument('--match-id', default='derby-001')
    parser.add_argument('--home-team', default='Red Star')
    parser.add_argument('--away-team', default='Partizan')
    parser.add_argument('--sensor-position', choices=['HOME_STAND', 'AWAY_STAND'], default='HOME_STAND')
    parser.add_argument('--sound-level', type=float, help='Fixed simulated dB value; otherwise cycle through 80, 100, 120.')
    parser.add_argument('--count', type=int, default=10, help='Number of readings; 0 means run until Ctrl+C.')
    parser.add_argument('--interval', type=float, default=1.0, help='Seconds between readings.')
    args = parser.parse_args()

    if urllib.parse.urlparse(args.url).scheme not in ('http', 'https'):
        parser.error('--url must use HTTP or HTTPS')
    if args.count < 0 or not math.isfinite(args.interval) or args.interval < 0:
        parser.error('--count and --interval must be nonnegative and interval must be finite')
    if args.sound_level is not None and (not math.isfinite(args.sound_level) or not 0 <= args.sound_level <= 140):
        parser.error('--sound-level must be between 0 and 140')
    for name in ('device_id', 'match_id', 'home_team', 'away_team'):
        value = getattr(args, name).strip()
        if not value or len(value) > 80:
            parser.error(f'--{name.replace("_", "-")} must contain 1–80 characters')
        setattr(args, name, value)
    if args.home_team.casefold() == args.away_team.casefold():
        parser.error('home and away teams must differ')
    return args


def publish(url, payload):
    request = urllib.request.Request(
        url.rstrip('/') + '/api/measurements',
        data=json.dumps(payload).encode('utf-8'),
        headers={'Content-Type': 'application/json'},
        method='POST',
    )
    with urllib.request.urlopen(request, timeout=10) as response:
        return json.load(response)


def main():
    args = parse_args()
    levels = itertools.cycle([80.0, 100.0, 120.0])
    readings = range(args.count) if args.count else itertools.count()
    try:
        for index in readings:
            payload = {
                'deviceId': args.device_id,
                'matchId': args.match_id,
                'homeTeam': args.home_team,
                'awayTeam': args.away_team,
                'sensorPosition': args.sensor_position,
                'soundLevel': args.sound_level if args.sound_level is not None else next(levels),
                'timestamp': dt.datetime.now(dt.timezone.utc).isoformat().replace('+00:00', 'Z'),
            }
            stored = publish(args.url, payload)
            print(f"{index + 1}: stored {stored['id']} | {payload['sensorPosition']} | {payload['soundLevel']:.1f} dB", flush=True)
            if not args.count or index + 1 < args.count:
                time.sleep(args.interval)
    except KeyboardInterrupt:
        print('\nPublisher stopped.')
    except urllib.error.HTTPError as error:
        print(f'HTTP {error.code}: {error.read().decode("utf-8", errors="replace")}', file=sys.stderr)
        return 1
    except (urllib.error.URLError, TimeoutError) as error:
        # Do not retry POST blindly: a timeout may occur after the reading was already saved.
        print(f'Publish failed: {error}. Check stored measurements before retrying.', file=sys.stderr)
        return 1
    return 0


if __name__ == '__main__':
    sys.exit(main())
