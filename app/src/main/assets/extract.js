(function (keyword) {
  var clean = function (s) { return (s || '').replace(/\s+/g, ' ').trim(); };
  // The form button shows the real page has loaded (not an error or security check page).
  if (document.readyState !== 'complete' || !document.getElementById('MainContent_btn_show_data'))
    return { ready: false };

  var key = clean(keyword).toLowerCase();
  var out = { ready: true, tables: 0, rows: 0, updated: '', matches: [] };
  var u = /Last Updated On\s*:\s*([0-9-]+ [0-9:]+)/i.exec(clean(document.body.textContent));
  if (u) out.updated = u[1];

  // Covers every data table, whatever the second one is called for each DISCOM.
  document.querySelectorAll('table[id^="MainContent_GV_"]').forEach(function (table) {
    var planned = table.id === 'MainContent_GV_SurakshaKavach';
    var t = planned ? ['Planned', 5, 6] : ['Additional', 5, 8];
    if (!table.rows.length) return;
    out.tables++;
    var heads = Array.prototype.map.call(table.rows[0].cells, function (c) { return clean(c.textContent); });
    for (var i = 1; i < table.rows.length; i++) {
      var cells = Array.prototype.map.call(table.rows[i].cells, function (c) { return clean(c.textContent); });
      out.rows++;
      if (!key || cells.join(' | ').toLowerCase().indexOf(key) < 0) continue;
      out.matches.push({
        title: t[0] + ': ' + cells[t[1]] + ' @ ' + cells[t[2]],
        text: cells.map(function (v, n) { return v ? heads[n] + ': ' + v : ''; })
                   .filter(Boolean).join('\n')
      });
    }
  });
  return out;
})
