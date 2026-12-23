"""Exercise the packaged workspaces in Chromium and emit real v2 payloads for Android tests."""
import json
from pathlib import Path
from urllib.parse import urlparse
from playwright.sync_api import sync_playwright

assets = Path("lemuroid-app/src/main/assets/cartlink")
cases = [
    ("arcade-scores", "arcade-scores", "game-seed-1", "Pac-Man", "Guides"),
    ("trackrecords", "trackrecords-iota", "gran-turismo-7", "Monza", "Reference times"),
    ("deckbench", "deckbench-five", "pokemon-tcg-gbc", "Pokemon Trading Card Game", "Card games"),
]
fixtures = []
bridge = """editionId=>{
    window.messages=[];
    const nonce=location.hash.slice(1), channel=new MessageChannel();
    window.sendToView=fields=>channel.port1.postMessage(JSON.stringify({v:2,nonce,...fields}));
    channel.port1.onmessage=e=>{
        if(e.data==='ready/2/'+nonce)return sendToView({type:'search-init'});
        const msg=JSON.parse(e.data);
        messages.push(msg);
        if(msg.type==='context-request')sendToView({type:'context-response',topic:'game',requestId:1,data:{editionId}});
    };
    window.postMessage('cartlink/1/'+nonce,location.origin,[channel.port2]);
}"""


def run(browser, site, host, edition, term, category):
    page = browser.new_page(viewport={"width": 340, "height": 640}, has_touch=True)
    page.set_default_timeout(4000)
    session = page.context.new_cdp_session(page)
    session.send("Performance.enable")
    failures, requests = [], []
    page.on("pageerror", lambda e: failures.append(str(e)))
    origin = "https://" + host + ".vercel.app"

    def local(route):
        url = urlparse(route.request.url)
        name = url.path.split("/")[-1]
        requests.append(name)
        assert route.request.url.startswith(origin + "/cartlink/")
        assert name in ("index.html", "view.css", "view.js", "data.json")
        route.fulfill(path=assets / (site + ".json" if name == "data.json" else name))

    def wait_for(js, arg=None):
        for _ in range(100):
            if page.evaluate(js, arg):
                return
            page.wait_for_timeout(20)
        raise AssertionError((js, failures))

    def heap():
        session.send("HeapProfiler.collectGarbage")
        return session.send("Runtime.getHeapUsage")["usedSize"]

    def tasks():
        return next(m["value"] for m in session.send("Performance.getMetrics")["metrics"]
                    if m["name"] == "TaskDuration")

    page.route("**/*", local)
    baseline = heap()
    page.goto(origin+"/cartlink/index.html?cartlink=1&embed=1#qa")
    page.evaluate(bridge, edition)
    wait_for("id=>game.value===id", arg=edition)
    ready = page.evaluate("performance.now()")
    used = heap() - baseline
    start = tasks()
    page.wait_for_timeout(1000)
    idle = tasks() - start
    assert len(requests) == 4, requests
    assert not failures, failures
    page.evaluate("sendToView({type:'search',query:'',kind:'all',offset:0,requestId:2})")
    wait_for("messages.some(m=>m.type==='search-results'&&m.results.length)")
    page.evaluate("sendToView({type:'open-record',id:'r0',kind:'all',nonce:'stale'})")
    assert page.locator("#detail").is_hidden()
    page.focus("#game")
    page.keyboard.press("ArrowDown")
    assert page.evaluate("document.activeElement.id") == "query"
    page.select_option("#game", index=2)
    page.select_option("#game", index=0)
    page.fill("#query", "no-such-reference")
    assert "No matches" in page.inner_text("#count")
    page.fill("#query", term)
    page.get_by_text(category, exact=True).tap()
    page.locator("#results button").first.tap()
    assert "undefined" not in page.inner_text("body") and "[object" not in page.inner_text("body")
    if site == "trackrecords":
        assert page.locator(".tool select").first.input_value() == "monza"
        page.locator(".tool select").nth(1).select_option("gt7-mazda-787b")
        page.screenshot(path="build/reports/racing-workspace.png", full_page=True)
    page.set_viewport_size({"width": 640, "height": 280})
    assert page.evaluate("document.documentElement.scrollWidth<=innerWidth")
    if site == "arcade-scores":
        page.fill("input[placeholder='Target score']", "500")
    page.fill(".tool label input", "60")
    assert page.inner_text("output") in ("440 points to go", "60.000 s faster", "Within the deck size limits")
    page.locator(".actions button").first.focus()
    page.keyboard.press("ArrowRight")
    page.keyboard.press("Enter")
    wait_for("messages.some(m=>m.type==='reference')")
    assert not failures, failures
    assert len(requests) == 4
    cards = page.evaluate("records.map(r=>({...card(r),v:2,type:'reference',nonce:'qa'}))")
    assert len(cards) == {"arcade-scores": 416, "trackrecords": page.evaluate(
        "data.tracks && data.tracks.reduce((n,t)=>n+t.presentations.length,0)+data.cars.length+data.games.length+data.referenceBests.length"
    ), "deckbench": page.evaluate("records.length")}[site]
    if site == "arcade-scores":
        offset = page.evaluate("messages.length")
        page.evaluate("""() => {
            for (const r of records.filter(r => r.kind === "games")) {
                openRecord(r);
                document.querySelector(".actions button:last-child").click();
            }
        }""")
        wait_for("n => messages.length >= n", offset + 104)
        tools = page.evaluate("start => messages.splice(start)", offset)
        assert len(tools) == 104 and all(x["interactive"]["id"].startswith("as-") for x in tools)
        cards.extend(tools)
    if site == "trackrecords":
        offset = page.evaluate("messages.length")
        page.evaluate("""() => {
            for(const r of records.filter(r => r.kind==='games')){
                openRecord(r);
                [...document.querySelectorAll('#detail button')].find(b=>b.textContent==='Pin Race Engineer').click();
            }
        }""")
        wait_for("n => messages.length >= n", offset + 170)
        tools = page.evaluate("start => messages.splice(start)", offset)
        assert len(tools)==170 and all(x["interactive"]["id"].startswith("tr-") for x in tools)
        cards.extend(tools)
    if site == "deckbench":
        page.set_viewport_size({"width": 360, "height": 700})
        page.screenshot(path="build/reports/db-context.png", full_page=True)
        page.evaluate("document.getElementById('reveal').click()")
        cards = page.evaluate("records.map(r=>({...card(r),v:2,type:'reference',nonce:'qa'}))")
        offset = page.evaluate("messages.length")
        count = page.evaluate("""() => {
            let n=0;
            for(const r of records){
                openRecord(r);
                for(const b of document.querySelectorAll('.actions button')){
                    if(b.textContent.endsWith('Workshop')){b.click();n++;}
                }
            }
            return n;
        }""")
        wait_for("n => messages.length >= n", offset + count)
        tools = page.evaluate("start => messages.splice(start)", offset)
        assert count >= 277 and all(x["interactive"]["id"].startswith("db-") for x in tools)
        cards.extend(tools)
    fixtures.extend(page.evaluate("messages"))
    print(f"{site} {len(cards)} records, {ready:.1f} ms, heap delta {used} B, idle {idle*1000:.2f} ms/s")
    page.evaluate("sendToView({type:'open-record',id:'r0',kind:'all'})")
    wait_for("document.querySelector('h1').textContent===records[0].title")
    page.route("**/data.json", lambda route: route.fulfill(status=404, body=""))
    page.reload()
    page.evaluate(bridge, None)
    wait_for("document.getElementById('status').textContent.includes('unavailable')")
    assert page.locator("#browse").is_hidden()
    page.close()
    return cards


with sync_playwright() as engine:
    chromium = engine.chromium.launch(executable_path="/usr/bin/chromium")
    all_cards = [card for case in cases for card in run(chromium, *case)]
    assert not chromium.contexts
    chromium.close()
out = Path("lemuroid-app/src/test/resources/cartlink")
out.mkdir(exist_ok=True, parents=True)
(out / "catalogues.json").write_text(json.dumps(fixtures, indent=2, ensure_ascii=False)+"\n")
(out / "all.json").write_text("[\n" + ",\n".join(json.dumps(r, ensure_ascii=False) for r in all_cards) + "\n]\n")
