import runpy
from pathlib import Path

summarize = runpy.run_path(str(Path(__file__).resolve().parents[1] / 'soak_report.py'))['summarize']
rows = [dict(elapsed_s=str(t), agent_pid='10', tcp_established='1',
             agent_rss_kib='1000', tablet_pss_kib='500',
             battery_pct='85', temp_tenths_c='300') for t in range(0,28801,60)]
assert summarize(rows)['eight_hour_samples_ok']
assert not summarize(rows[:-1])['eight_hour_samples_ok']
assert not summarize(rows[:30]+rows[31:])['eight_hour_samples_ok']
for key, value in [('agent_pid','42'), ('tcp_established','0'), ('tcp_established',''),
                   ('agent_rss_kib',''), ('tablet_pss_kib','')]:
    changed = rows.copy()
    changed[40] = {**rows[40], key:value}
    assert not summarize(changed)['eight_hour_samples_ok']
print('Eight-hour coverage, gaps, restart and missing data checks passed')
