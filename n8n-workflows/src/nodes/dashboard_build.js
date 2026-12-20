// @include core,schedule,dashboard
// Today's dashboard. No row yet -> build it from the operating profile and save it. Never fails.
const c = loadContext('@@GUARD@@', '@@SETTINGS@@', '@@STATE@@');
return [{ json: {
  response: toDashboardDto(c.dash, c.now, c.profile, c.g.sheet_url),
  write: !c.existed && c.canWrite,
  row: stateRow(c.dash, c.g.sheet_url, c.now),
} }];
