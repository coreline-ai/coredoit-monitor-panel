"""Run only after visually checking the IM-H842 numeric pad and test window."""
import os
import pathlib
import subprocess
import sys
import time

STATE = pathlib.Path(__file__).resolve().parents[2] / 'build' / 'guard-pad.state'


def wait_count(count):
    deadline = time.monotonic() + 1
    while time.monotonic() < deadline:
        with STATE.open() as f:
            age = time.time() - os.fstat(f.fileno()).st_mtime
            value = f.read()
        if not 0 <= age < .25:
            raise SystemExit('stale window')
        if value == f'READY {count}':
            return
        if not count or value != f'READY {count-1}':
            raise SystemExit('focus or sequence changed')
        time.sleep(.01)
    raise SystemExit('missing receipt')


if __name__ == '__main__':
    serial, port, *args = sys.argv[1:]
    count = int(args[0]) if args else 1200
    if len(args)>1 or not 1 <= count <= 1200 or port not in ('5037','5041'):
        raise SystemExit('expected SERIAL PORT [1..1200]')
    adb = ['adb', '-P', port, '-s', serial, 'shell']
    def check_pad():
        line = subprocess.check_output(adb+['dumpsys window | grep mCurrentFocus'], timeout=4)
        if b'com.coredoit.panel/com.coredoit.panel.MainActivity' not in line:
            raise SystemExit('tablet window changed')
    check_pad()
    start = time.monotonic()
    for i in range(count):
        if i and i % 60 == 0:
            check_pad()
        time.sleep(max(0, start + .25*i - time.monotonic()))
        wait_count(i)
        subprocess.run(adb+['input','tap',str((575,832,1085)[i%3]),'763'],check=True,timeout=2)
        wait_count(i+1)
        if (i+1)%60 == 0 or i+1 == count:
            print(i+1, round(time.monotonic()-start,2), flush=True)
