const ROW = 26, STEP = 22;

/** An indented tree: it stays readable on a phone, where a wide chart would not. */
export default function OrgChart({ graph, viewerId, lit }) {
  const rows = [];
  const walk = (e, depth) => {
    const row = { e, depth, y: rows.length * ROW + ROW / 2 };
    rows.push(row);
    row.children = graph.directReports(e.id).map((c) => walk(c, depth + 1));
    return row;
  };
  graph.people.filter((e) => !e.managerId).forEach((e) => walk(e, 0));
  const x = (depth) => 10 + depth * STEP;

  return (
    <svg viewBox={`0 0 360 ${rows.length * ROW}`} role="img" aria-label={`Reporting tree of ${rows.length} people`}>
      {rows.flatMap((r) => r.children.map((c) => (
        <path key={c.e.id} className={lit.includes(r.e.id) && lit.includes(c.e.id) ? 'lit' : ''} d={`M${x(r.depth)} ${r.y}V${c.y}H${x(c.depth)}`} />
      )))}
      {rows.map((r) => (
        <g key={r.e.id} className={[lit.includes(r.e.id) && 'lit', r.e.id === viewerId && 'you'].filter(Boolean).join(' ')}>
          <circle cx={x(r.depth)} cy={r.y} r="5" />
          <text x={x(r.depth) + 12} y={r.y + 4}>{r.e.name}<tspan dx="6">{r.e.id === viewerId ? 'you' : r.e.title}</tspan></text>
        </g>
      ))}
    </svg>
  );
}
