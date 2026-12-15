import tempfile, os, json, subprocess, sys, runpy
from pathlib import Path

script=Path(__file__).resolve().parents[1]/"usage.py"
with tempfile.TemporaryDirectory() as tmp:
    os.environ["HOME"]=tmp
    settings=Path(tmp)/".claude/settings.json"
    settings.parent.mkdir()
    original={"statusLine":{"type":"command","command":"cat","padding":1},"untouched":True}
    settings.write_text(json.dumps(original))
    def execute(*args):
        subprocess.check_call([sys.executable,"-I",script,*args])
    execute("install")
    execute("install")
    cmd=json.loads(settings.read_text())["statusLine"]["command"]
    raw=b'{"private":"not sent","rate_limits":{"five_hour":{"used_percentage":0},"seven_day":{"used_percentage":100}}}\n'
    assert subprocess.check_output(["/bin/sh","-c",cmd],input=raw)==raw
    u=runpy.run_path(str(script))
    assert [w["used"] for w in u["read_claude"]()["windows"]]==[0,100]
    assert "private" not in u["CACHE"].read_text()
    for value in (-1,101,True,None,float("nan")):
        assert not u["window"](value,300,None)
    context=b'{"context_window":{"total_input_tokens":42,"total_output_tokens":8},"private":"secret"}'
    assert subprocess.check_output(["/bin/sh","-c",cmd],input=context)==context
    value=u["read_claude"]()
    assert value["contextTokens"]==50 and value["windows"]==[] and "secret" not in u["CACHE"].read_text()
    assert "contextTokens" not in u["claude"]({"context_window":{"total_input_tokens":True,"total_output_tokens":1}})
    assert u["window"](0,300,-1) is None
    execute("restore")
    assert json.loads(settings.read_text())==original and not u["CACHE"].exists()
    print("status line forwarding, backup, restore, filtering and boundaries OK")

    for failure, expected in [(FileNotFoundError(), "missing"),(subprocess.TimeoutExpired("cli",1), "timeout")]:
        def fail():
            raise failure
        assert u["safe"](fail)=={"state":expected}
    u["atomic"](u["CACHE"],json.dumps({"at":1,"windows":[]}))
    assert u["read_claude"]()=={"state":"old"}
    print("missing CLI, timeout and stale usage OK")

    calls=[]
    def cli(name,args):
        calls.append(args)
        if args==["usage","--json"]:
            raise subprocess.CalledProcessError(1,args)
        if args[0]=="sessions":
            return "12345678-1111-2222-3333-1234567890ab"
        if len(calls)==3:
            raise subprocess.TimeoutExpired("grok",1)
        return '{"session":{"totalTokens":123,"title":"private"}}'
    u["grok"].__globals__["call"]=cli
    result=u["grok"]()
    assert result["tokens"]==123 and len(calls)==5 and set(result)=={"at","tokens"}
    u["grok"].__globals__["call"]=lambda *_:'{"usedPercent":70,"windowDurationMins":300}'
    assert u["grok"]()["windows"][0]["used"]==70
    print("Claude context, Grok retry, plan separation OK")
