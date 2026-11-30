// School page: the timetable of a picked class, live from OpenŠtudent's public API. The class is in the URL hash
// (skola/zs-snp/#9.C), so a link to one class's timetable can be shared.
(function () {
  var body = document.body;
  var school = body.dataset.school;
  var api = body.dataset.api;
  var out = document.getElementById("tt");
  var nav = document.querySelector(".week-nav");
  var label = document.querySelector(".wk-label");
  if (!out) return;
  var buttons = Array.prototype.slice.call(document.querySelectorAll(".cls"));
  var state = { cls: null, weeks: [], week: null };

  function esc(s) {
    return String(s == null ? "" : s).replace(/[&<>"]/g, function (c) {
      return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c];
    });
  }
  function weekLabel(w) {
    var d = new Date(w + "T00:00:00Z");
    var e = new Date(d.getTime() + 4 * 864e5);
    return "týden " + d.getUTCDate() + ". " + (d.getUTCMonth() + 1) + ". – " + e.getUTCDate() + ". " + (e.getUTCMonth() + 1) + ".";
  }

  function render(data) {
    if (!data.days || !data.days.length) {
      out.innerHTML = '<p class="muted">Na tenhle týden rozvrh ještě není.</p>';
      return;
    }
    var today = new Date().toISOString().slice(0, 10);
    out.innerHTML = data.days
      .map(function (d) {
        var lessons = d.lessons.length
          ? d.lessons
              .map(function (l) {
                var tag = l.cancelled ? '<em class="tag off">odpadá</em>' : l.added ? '<em class="tag add">přidaná</em>' : l.changed ? '<em class="tag chg">změna</em>' : "";
                var meta = [l.room, l.teacher, l.group ? "sk. " + l.group : ""].filter(Boolean).map(esc).join(" · ");
                return (
                  '<li class="' + (l.cancelled ? "gone" : "") + '"><span class="t">' + esc(l.start) + "–" + esc(l.end) + "</span>" +
                  '<b title="' + esc(l.subjectName) + '">' + esc(l.subject) + "</b>" + tag + '<span class="m">' + meta + "</span></li>"
                );
              })
              .join("")
          : '<li class="free"><span class="m">Volno</span></li>';
        return '<div class="day' + (d.date === today ? " today" : "") + '"><h3>' + esc(d.label) + "</h3><ul>" + lessons + "</ul></div>";
      })
      .join("");
  }

  function load() {
    if (!state.cls) return;
    out.setAttribute("aria-busy", "true");
    var url = api + "/api/public/timetable/" + encodeURIComponent(school) + "/" + encodeURIComponent(state.cls) + (state.week ? "?week=" + state.week : "");
    fetch(url)
      .then(function (r) {
        return r.json();
      })
      .then(function (data) {
        state.weeks = data.weeks || [];
        state.week = data.week;
        if (nav) {
          nav.hidden = state.weeks.length < 2;
          label.textContent = weekLabel(data.week);
          var i = state.weeks.indexOf(data.week);
          nav.querySelector('[data-step="-1"]').disabled = i <= 0;
          nav.querySelector('[data-step="1"]').disabled = i < 0 || i >= state.weeks.length - 1;
        }
        render(data);
      })
      .catch(function () {
        out.innerHTML = '<p class="muted">Rozvrh se teď nepodařilo načíst. Zkus to za chvíli, nebo ho otevři v appce.</p>';
      })
      .finally(function () {
        out.removeAttribute("aria-busy");
      });
  }

  function pick(cls, push) {
    if (!buttons.some(function (b) { return b.dataset.class === cls; })) return;
    state.cls = cls;
    state.week = null;
    buttons.forEach(function (b) {
      b.setAttribute("aria-pressed", String(b.dataset.class === cls));
    });
    if (push) history.replaceState(null, "", "#" + encodeURIComponent(cls));
    load();
  }

  buttons.forEach(function (b) {
    b.addEventListener("click", function () {
      pick(b.dataset.class, true);
    });
  });
  if (nav)
    nav.addEventListener("click", function (ev) {
      var step = ev.target.closest && ev.target.closest(".wk");
      if (!step) return;
      var i = state.weeks.indexOf(state.week) + Number(step.dataset.step);
      if (i < 0 || i >= state.weeks.length) return;
      state.week = state.weeks[i];
      load();
    });

  var fromHash = decodeURIComponent(location.hash.slice(1));
  if (fromHash) pick(fromHash, false);
})();
