package com.unciv.app.server.online

/**
 * The admin page, served at /admin: one plain HTML document with its script. It asks for the admin key and uses the
 * /online/admin calls with it. Kept free of the dollar sign, so the Kotlin string needs no escapes.
 */
internal val adminPageHtml = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Online world admin</title>
<style>
  body { font-family: system-ui, sans-serif; margin: 0 auto; max-width: 1000px; padding: 16px; color: #1d1d1f; background: #f4f4f2; }
  h1 { font-size: 22px; margin: 4px 0 12px; }
  h2 { font-size: 17px; margin: 22px 0 8px; }
  section { background: #fff; border: 1px solid #d6d6d2; border-radius: 8px; padding: 12px 16px; margin-bottom: 14px; }
  label { display: inline-flex; flex-direction: column; font-size: 13px; color: #4a4a48; margin: 0 14px 10px 0; }
  input, select { font-size: 15px; padding: 5px 7px; border: 1px solid #b9b9b4; border-radius: 5px; margin-top: 3px; }
  input[type=number] { width: 7em; }
  input[type=checkbox] { width: auto; margin-top: 8px; }
  button { font-size: 14px; padding: 6px 14px; border-radius: 5px; border: 1px solid #2d4a6b; background: #2d4a6b; color: #fff; cursor: pointer; }
  button.plain { background: #fff; color: #2d4a6b; }
  button.danger { background: #fff; color: #9b2c2c; border-color: #9b2c2c; }
  table { border-collapse: collapse; width: 100%; font-size: 14px; }
  th, td { text-align: left; padding: 5px 6px; border-bottom: 1px solid #e3e3df; vertical-align: middle; }
  th { color: #4a4a48; font-weight: 600; }
  #status { min-height: 1.4em; margin: 8px 0; font-weight: 600; }
  #status.bad { color: #9b2c2c; } #status.good { color: #276b3a; }
  .note { font-size: 13px; color: #5c5c58; margin: 4px 0 10px; }
  .grid { display: flex; flex-wrap: wrap; }
</style>
</head>
<body>
<h1>Online world admin</h1>
<section>
  <label>Admin key <input id="key" type="password" autocomplete="off"></label>
  <button id="load">Load</button>
  <div id="status"></div>
</section>

<div id="main" hidden>
<section>
  <h2>Fights and protection</h2>
  <div class="grid">
    <label>Fight rounds <input id="rounds" type="number"></label>
    <label>Fight turn (seconds) <input id="turnSeconds" type="number"></label>
    <label>Defenders wake at (hexes) <input id="wakeDistance" type="number"></label>
    <label>Attackers arrive this far from a random town (hexes) <input id="entryDistance" type="number"></label>
    <label>Extra protection for new players, on top of clearing their barbarians (hours) <input id="immuneHours" type="number"></label>
    <label>Protection ends when they attack <input id="immuneEndsOnAttack" type="checkbox"></label>
  </div>
  <h2>Calendar</h2>
  <p class="note">Each player's own calendar, from the day they choose a country. Years before 0 are BC. A change applies
    from now on: calendars keep the year they reached.</p>
  <div class="grid">
    <label>A server day (minutes) <input id="dayMinutes" type="number"></label>
  </div>
  <table><thead><tr><th>From year</th><th>To year</th><th>Years a day</th><th></th></tr></thead><tbody id="rows"></tbody></table>
  <p><button class="plain" id="addRow">Add a row</button></p>
  <h2>Era gate</h2>
  <p class="note">A player cannot research an era's techs before their calendar reaches its year. Research runs in real
    time: one turn of science takes the era's minutes, and each land is sped up when needed to finish an era's techs before
    the next era opens.</p>
  <table><thead><tr><th>Era</th><th>Opens in year</th><th>Minutes per research turn</th></tr></thead><tbody id="eras"></tbody></table>
  <div class="grid">
    <label>Finish an era's techs this early (minutes before the next era) <input id="catchUpMarginMinutes" type="number"></label>
    <label>The last era's techs get (days) <input id="lastEraDays" type="number"></label>
  </div>
  <h2>Gate era of late techs</h2>
  <table><thead><tr><th>Tech</th><th>Gate era</th></tr></thead><tbody id="techs"></tbody></table>
  <h2>Time items</h2>
  <div class="grid">
    <label>Time machine (years) <input id="machineYears" type="number"></label>
    <label>Accelerator speed (times) <input id="acceleratorSpeed" type="number"></label>
    <label>Accelerator lasts (hours) <input id="acceleratorHours" type="number"></label>
    <label>Research accelerator speed (times) <input id="researchAcceleratorSpeed" type="number"></label>
    <label>Research accelerator lasts (hours) <input id="researchAcceleratorHours" type="number"></label>
  </div>
  <h2>Vassals</h2>
  <div class="grid">
    <label>Time to choose after taking a capital (minutes) <input id="choiceMinutes" type="number"></label>
    <label>A new vassal cannot revolt for (minutes) <input id="vassalLockMinutes" type="number"></label>
    <label>Most tribute a master sets (% of gold income) <input id="maxTributePercent" type="number"></label>
    <label>Most units a vassal sends as support <input id="supportArmies" type="number"></label>
    <label>Time to send support (minutes) <input id="supportMinutes" type="number"></label>
    <label>A given tech costs (gems) <input id="techGemCost" type="number"></label>
    <label>Changing country costs (gems) <input id="countryChangeGems" type="number"></label>
    <label>Vassals behind their master get free time items <input id="freeItems" type="checkbox"></label>
  </div>
  <p><button id="save">Save settings</button></p>
</section>

<section>
  <h2>Players</h2>
  <p class="note">Give time items, or reset a land to a starter land (not while its player is in a fight).</p>
  <p>Give everyone:
    <input id="allMachines" type="number" min="0" value="0" title="Time machines"> time machines,
    <input id="allAccelerators" type="number" min="0" value="0" title="Accelerators"> accelerators,
    <input id="allResearch" type="number" min="0" value="0" title="Research accelerators"> research accelerators,
    <input id="allGems" type="number" min="0" value="0" title="Gems"> gems
    <button id="giveAll">Give</button></p>
  <table><thead><tr><th>Player</th><th>Country</th><th>Year</th><th>Machines</th><th>Accelerators</th><th>Gems</th><th>Research accelerators</th><th>Accelerator until</th>
    <th>Research accelerator until</th><th>Protected until</th><th>In a fight</th><th>Give machines, accelerators, gems, research accelerators</th><th></th></tr></thead>
    <tbody id="players"></tbody></table>
</section>
</div>

<script>
var settings = null;
var intFields = ["rounds", "turnSeconds", "wakeDistance", "entryDistance", "immuneHours", "dayMinutes", "machineYears", "acceleratorSpeed", "acceleratorHours", "choiceMinutes", "vassalLockMinutes", "maxTributePercent", "supportArmies", "supportMinutes", "techGemCost", "countryChangeGems", "researchAcceleratorSpeed", "researchAcceleratorHours", "catchUpMarginMinutes", "lastEraDays"];
function el(id) { return document.getElementById(id); }
function status(text, good) { var s = el("status"); s.textContent = text; s.className = good ? "good" : "bad"; }
function yearText(y) { return y < 0 ? (-y) + " BC" : y + " AD"; }
function dateText(ms) { return ms > Date.now() ? new Date(ms).toLocaleString() : ""; }
function cell(row, content) { var td = document.createElement("td"); if (content instanceof Node) td.appendChild(content); else td.textContent = content; row.appendChild(td); return td; }
function numberInput(value, width) { var i = document.createElement("input"); i.type = "number"; i.value = value; if (width) i.style.width = width; return i; }
function button(text, kind, onClick) { var b = document.createElement("button"); b.textContent = text; if (kind) b.className = kind; b.onclick = onClick; return b; }

function call(method, path, body) {
  var options = { method: method, headers: { "X-Admin-Key": el("key").value } };
  if (body !== undefined) { options.headers["Content-Type"] = "application/json"; options.body = JSON.stringify(body); }
  return fetch(path, options).then(function (response) {
    return response.text().then(function (text) {
      var data = null; try { data = JSON.parse(text); } catch (e) {}
      if (!response.ok) throw new Error(data && data.message ? data.message : "Error " + response.status);
      return data;
    });
  });
}

function addRowInputs(row) {
  var tr = document.createElement("tr");
  cell(tr, numberInput(row.fromYear)); cell(tr, numberInput(row.toYear)); cell(tr, numberInput(row.yearsPerDay));
  cell(tr, button("Remove", "plain", function () { tr.remove(); }));
  el("rows").appendChild(tr);
}

function showSettings(s) {
  settings = s;
  intFields.forEach(function (f) { el(f).value = s[f]; });
  el("immuneEndsOnAttack").checked = s.immuneEndsOnAttack;
  el("freeItems").checked = s.freeItems;
  el("rows").innerHTML = ""; s.calendar.forEach(addRowInputs);
  el("eras").innerHTML = "";
  Object.keys(s.eraYears).forEach(function (era) {
    var tr = document.createElement("tr"); tr.dataset.era = era;
    cell(tr, era); cell(tr, numberInput(s.eraYears[era])); cell(tr, numberInput(s.researchMinutes[era] || 60));
    el("eras").appendChild(tr);
  });
  el("techs").innerHTML = "";
  Object.keys(s.techEras).forEach(function (tech) {
    var tr = document.createElement("tr"); tr.dataset.tech = tech;
    var select = document.createElement("select");
    Object.keys(s.eraYears).forEach(function (era) {
      var o = document.createElement("option"); o.value = era; o.textContent = era; o.selected = era === s.techEras[tech]; select.appendChild(o);
    });
    cell(tr, tech); cell(tr, select);
    el("techs").appendChild(tr);
  });
}

function readSettings() {
  var s = JSON.parse(JSON.stringify(settings));
  intFields.forEach(function (f) { s[f] = parseInt(el(f).value, 10); });
  s.immuneEndsOnAttack = el("immuneEndsOnAttack").checked;
  s.freeItems = el("freeItems").checked;
  s.calendar = Array.prototype.map.call(el("rows").children, function (tr) {
    var i = tr.querySelectorAll("input");
    return { fromYear: parseInt(i[0].value, 10), toYear: parseInt(i[1].value, 10), yearsPerDay: parseInt(i[2].value, 10) };
  });
  Array.prototype.forEach.call(el("eras").children, function (tr) {
    var i = tr.querySelectorAll("input");
    s.eraYears[tr.dataset.era] = parseInt(i[0].value, 10);
    s.researchMinutes[tr.dataset.era] = parseInt(i[1].value, 10);
  });
  Array.prototype.forEach.call(el("techs").children, function (tr) { s.techEras[tr.dataset.tech] = tr.querySelector("select").value; });
  return s;
}

function showPlayers(players) {
  var body = el("players"); body.innerHTML = "";
  players.forEach(function (p) {
    var tr = document.createElement("tr");
    cell(tr, p.username); cell(tr, p.nation); cell(tr, yearText(p.year)); cell(tr, p.machines); cell(tr, p.accelerators); cell(tr, p.gems); cell(tr, p.researchAccelerators);
    cell(tr, dateText(p.acceleratorUntil)); cell(tr, dateText(p.researchAcceleratorUntil)); cell(tr, dateText(p.immuneUntil)); cell(tr, p.inFight ? "Yes" : "");
    var machines = numberInput(0, "4em"), accelerators = numberInput(0, "4em"), gems = numberInput(0, "4em"), research = numberInput(0, "4em");
    var give = document.createElement("span");
    [machines, accelerators, gems, research].forEach(function (input) { give.appendChild(input); give.appendChild(document.createTextNode(" ")); });
    give.appendChild(button("Give", "", function () {
      send("/online/admin/give", { playerId: p.id, machines: parseInt(machines.value, 10) || 0, accelerators: parseInt(accelerators.value, 10) || 0,
        gems: parseInt(gems.value, 10) || 0, researchAccelerators: parseInt(research.value, 10) || 0 }, "Given to " + p.username);
    }));
    cell(tr, give);
    cell(tr, button("Reset land", "danger", function () {
      if (confirm("Reset " + p.username + "'s land to a starter land? Everything built there is lost.")) send("/online/admin/lands/" + p.id + "/reset", {}, p.username + "'s land was reset");
    }));
    body.appendChild(tr);
  });
}

function load() {
  return call("GET", "/online/settings").then(showSettings)
    .then(function () { return call("GET", "/online/admin/players"); })
    .then(function (players) { showPlayers(players); el("main").hidden = false; });
}

function send(path, body, done) {
  call("POST", path, body).then(function () { return load(); }).then(function () { status(done, true); })
    .catch(function (e) { status(e.message, false); });
}

el("load").onclick = function () { load().then(function () { status("Loaded", true); }).catch(function (e) { status(e.message, false); }); };
el("addRow").onclick = function () {
  var rows = el("rows").children, last = rows.length ? parseInt(rows[rows.length - 1].querySelectorAll("input")[1].value, 10) : -4000;
  addRowInputs({ fromYear: last, toYear: last + 100, yearsPerDay: 1 });
};
el("save").onclick = function () { send("/online/admin/settings", readSettings(), "Settings saved"); };
el("giveAll").onclick = function () {
  send("/online/admin/give", { machines: parseInt(el("allMachines").value, 10) || 0, accelerators: parseInt(el("allAccelerators").value, 10) || 0,
    gems: parseInt(el("allGems").value, 10) || 0, researchAccelerators: parseInt(el("allResearch").value, 10) || 0 }, "Given to everyone");
};
</script>
</body>
</html>
"""
