(function (areas, today, tomorrow, nowMin) {
  var clean = function (s) { return (s || '').replace(/\s+/g, ' ').trim(); };
  // The form button shows the real page has loaded (not an error or security check page).
  if (document.readyState !== 'complete' || !document.getElementById('MainContent_btn_show_data'))
    return { ready: false };

  var out = { ready: true, error: '', note: '', rows: 0, updated: '', names: [], matches: [] };
  var u = /Last Updated On\s*:\s*([0-9-]+ [0-9:]+)/i.exec(clean(document.body.textContent));
  if (u) out.updated = u[1];

  // Only the planned outage table is used.
  var table = document.getElementById('MainContent_GV_SurakshaKavach');
  if (!table || !table.rows.length) { out.error = 'No planned outage table on the page.'; return out; }
  var heads = Array.prototype.map.call(table.rows[0].cells, function (c) { return clean(c.textContent); });
  var find = function (re) {
    for (var i = 0; i < heads.length; i++) if (re.test(heads[i])) return i;
    return -1;
  };
  var col = {
    circle: find(/circle/i), division: find(/division/i), gss: find(/GSS/i),
    feeder: find(/feeder/i), areas: find(/areas? affected/i),
    from: find(/date of outage/i), to: find(/restoration/i)
  };
  var missing = Object.keys(col).filter(function (k) { return col[k] < 0; });
  if (missing.length) { out.error = 'The table columns have changed: ' + missing.join(', '); return out; }

  var months = ['JAN','FEB','MAR','APR','MAY','JUN','JUL','AUG','SEP','OCT','NOV','DEC'];
  var when = function (s) {
    var m = /(\d{1,2})-([A-Za-z]{3})-(\d{4})\s*(\d{1,2}:\d{2})?/.exec(s);
    if (!m) return null;
    var month = months.indexOf(m[2].toUpperCase()) + 1;
    if (!month) return null;
    return {
      day: Number(m[3]) * 10000 + month * 100 + Number(m[1]),
      date: ('0' + m[1]).slice(-2) + '-' + m[2].charAt(0).toUpperCase() + m[2].slice(1).toLowerCase(),
      time: m[4] ? ('0' + m[4]).slice(-5) : ''
    };
  };

  var seen = {};
  var addName = function (name) {
    name = name.replace(/\([^)]*$/, '').replace(/^[\s.]+|[\s.]+$/g, '');
    var key = name.toLowerCase();
    // Short codes such as MV-79 or P056 are not useful as suggestions.
    if (name.length < 3 || !/[a-z]/i.test(name) || /^[A-Za-z]{1,3}[-\s]?\d+$/.test(name) || seen[key]) return;
    seen[key] = true;
    out.names.push(name);
  };
  var wanted = areas.map(function (a) { return { name: a, key: clean(a).toLowerCase() }; })
                    .filter(function (a) { return a.key; });

  for (var i = 1; i < table.rows.length; i++) {
    var cells = Array.prototype.map.call(table.rows[i].cells, function (c) { return clean(c.textContent); });
    if (cells.length < heads.length) continue;
    out.rows++;

    // Circle and feeder names with numbers are not suggested (they are still searched).
    [cells[col.circle], cells[col.feeder]].forEach(function (v) { if (!/\d/.test(v)) addName(v); });
    addName(cells[col.division]);
    addName(cells[col.gss]);
    // Some websites number the areas ("1. ABC 2.DEF"); treat the numbers as separators.
    cells[col.areas].replace(/(^|[\s.,])\d{1,2}\s*[.)]\s*(?=[A-Za-z])/g, ',').split(',').forEach(addName);

    var searched = [col.circle, col.division, col.gss, col.feeder, col.areas]
        .map(function (n) { return cells[n].toLowerCase(); });
    var hit = wanted.filter(function (a) {
      return searched.some(function (v) { return v.indexOf(a.key) >= 0; });
    }).map(function (a) { return a.name; });
    if (!hit.length) continue;

    var from = when(cells[col.from]), to = when(cells[col.to]);
    // group: 0 tomorrow, 1 later or unreadable date, 2 today
    var group = 1;
    if (from) {
      var last = to ? to.day : from.day;
      if (from.day === tomorrow) group = 0;
      else if (from.day <= today) {
        if (last < today) continue; // already over
        group = 2;
      }
    }
    var time = from ? from.time : '';
    if (time && to && to.time) time += '–' + (to.day !== from.day ? to.date + ' ' : '') + to.time;
    out.matches.push({
      group: group,
      sort: from ? from.day + ' ' + from.time : '99999999',
      date: from ? from.date : cells[col.from],
      time: time,
      feeder: cells[col.feeder],
      areas: hit.join(', '),
      details: cells.map(function (v, n) { return v ? heads[n] + ': ' + v : ''; })
                    .filter(Boolean).join('\n')
    });
  }
  // Additional (emergency) outages: same-day events with times only, no restoration date.
  var extra = null;
  Array.prototype.forEach.call(document.querySelectorAll('table[id^="MainContent_GV_"]'), function (t) {
    if (!extra && t.id !== 'MainContent_GV_SurakshaKavach' && t.rows.length > 1) extra = t;
  });
  if (extra) {
    var eh = Array.prototype.map.call(extra.rows[0].cells, function (c) { return clean(c.textContent); });
    var ef = function (re) {
      for (var i = 0; i < eh.length; i++) if (re.test(eh[i])) return i;
      return -1;
    };
    var ec = {
      date: ef(/date of outage/i), division: ef(/^division/i), sub: ef(/^subdivision/i),
      section: ef(/^section/i), feeder: ef(/feeder|transformer/i), area: ef(/affected area/i),
      from: ef(/^from/i), to: ef(/^to/i)
    };
    var lacking = Object.keys(ec).filter(function (k) { return ec[k] < 0; });
    if (lacking.length) {
      out.note = 'The additional outage table has changed, so it was not searched.';
    } else {
      var minutes = function (s) {
        var m = /(\d{1,2}):(\d{2})/.exec(s);
        return m ? Number(m[1]) * 60 + Number(m[2]) : null;
      };
      for (var r = 1; r < extra.rows.length; r++) {
        var cells = Array.prototype.map.call(extra.rows[r].cells, function (c) { return clean(c.textContent); });
        if (cells.length < eh.length) continue;
        var found = wanted.filter(function (a) {
          return [ec.division, ec.sub, ec.section, ec.feeder, ec.area].some(function (n) {
            return cells[n].toLowerCase().indexOf(a.key) >= 0;
          });
        }).map(function (a) { return a.name; });
        if (!found.length) continue;

        var d = /(\d{1,2})-(\d{1,2})-(\d{4})/.exec(cells[ec.date]);
        var day = d ? Number(d[3]) * 10000 + Number(d[2]) * 100 + Number(d[1]) : today;
        var start = minutes(cells[ec.from]), end = minutes(cells[ec.to]);
        var endDay = day;
        if (d && start !== null && end !== null && end < start) {
          var next = new Date(Number(d[3]), Number(d[2]) - 1, Number(d[1]) + 1); // runs past midnight
          endDay = next.getFullYear() * 10000 + (next.getMonth() + 1) * 100 + next.getDate();
        }
        // Hide entries that have already ended; keep any whose end time cannot be read.
        if (end !== null ? (endDay < today || (endDay === today && end <= nowMin)) : endDay < today) continue;

        var month = d ? months[Number(d[2]) - 1] : '';
        out.matches.push({
          group: 3,
          sort: day + ' ' + ('0' + (start === null ? 0 : start)).slice(-5),
          date: d ? ('0' + d[1]).slice(-2) + '-' + month.charAt(0) + month.slice(1).toLowerCase() : cells[ec.date],
          time: cells[ec.from] + (cells[ec.to] ? '–' + cells[ec.to] : ''),
          feeder: cells[ec.feeder],
          areas: found.join(', '),
          details: cells.map(function (v, n) { return v ? eh[n] + ': ' + v : ''; })
                        .filter(Boolean).join('\n')
        });
      }
    }
  }
  out.matches.sort(function (a, b) {
    return a.group - b.group || (a.sort < b.sort ? -1 : a.sort > b.sort ? 1 : 0);
  });
  return out;
})
