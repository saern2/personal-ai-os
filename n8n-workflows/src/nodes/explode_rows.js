// One item per sheet row, taken from the "@@FIELD@@" list of the previous step.
const list = ($('@@SOURCE@@').first().json || {})['@@FIELD@@'];
return (Array.isArray(list) ? list : []).map(function (row) { return { json: { row: row } }; });
