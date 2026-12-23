import { useEffect, useMemo, useRef, useState } from 'react';
import csv from '../../src/main/resources/data/employees.csv?raw';
import policyText from '../../src/main/resources/data/policies.md?raw';
import { HrAgent, HrTools, PeopleGraph, PolicySearch, parseEmployees } from './hr.js';
import OrgChart from './OrgChart.jsx';

const policies = new PolicySearch(policyText);
const LOGINS = [
  { id: 'E010', role: 'Employee', tries: ['What is my net salary?', "What is Priya Nair's salary?", 'Apply 2 days of casual leave', 'meri kitni chhutti bachi hai?'] },
  { id: 'E005', role: 'Manager', tries: ['Who reports to me?', 'How many leaves does Sana Qureshi have?', "What is Priya Nair's salary?", 'Which engineers can write Spring Boot?'] },
  { id: 'E003', role: 'HR', tries: ["What is Priya Nair's salary?", 'Total payroll for Engineering', 'headcount', 'What is the notice period?'] },
];

export default function App() {
  const [people, setPeople] = useState(() => parseEmployees(csv));
  const [viewerId, setViewerId] = useState('E010');
  const [chats, setChats] = useState({});
  const [requests, setRequests] = useState([]);
  const [text, setText] = useState('');
  const end = useRef(null);

  const graph = useMemo(() => new PeopleGraph(people), [people]);
  const viewer = graph.person(viewerId);
  const login = LOGINS.find((l) => l.id === viewerId);
  const chat = chats[viewerId] || [];
  const last = chat.at(-1);
  const lit = last ? last.steps.flatMap((s) => s.result.about) : [];
  const toDecide = requests.filter((r) => r.status === 'Pending' && r.employeeId !== viewerId
    && (viewer.department === 'People' || graph.manages(viewerId, r.employeeId)));

  useEffect(() => { if (chat.length) end.current?.scrollIntoView({ block: 'nearest', behavior: 'smooth' }); }, [chat.length]);

  function ask(question) {
    if (!question.trim()) return;
    const answer = new HrAgent(new HrTools(graph, policies, viewerId)).ask(question.trim());
    setChats({ ...chats, [viewerId]: [...chat, { id: crypto.randomUUID(), question: question.trim(), ...answer }] });
    setText('');
  }

  function confirm(id, draft) {
    setRequests((all) => (all.some((r) => r.id === id) ? all : [...all, { id, ...draft, status: 'Pending' }]));
  }

  function decide(request, approve) {
    const person = graph.person(request.employeeId);
    const enough = person[request.type] >= request.days;
    if (approve && enough) setPeople(people.map((e) => (e.id === person.id ? { ...e, [request.type]: e[request.type] - request.days } : e)));
    setRequests(requests.map((r) => (r.id === request.id ? { ...r, status: approve && enough ? 'Approved' : 'Rejected' } : r)));
  }

  return (
    <>
      <header>
        <h1>HR Payroll Agent</h1>
        <p>Ask about pay, leave, people or policy. The same question gets a different answer depending on who is asking.</p>
        <nav aria-label="Links"><a href="https://github.com/2311Srajan/SAP-Style-Employee-Payroll-System">Code on GitHub</a></nav>
      </header>

      <main>
        <section className="talk" aria-label="Assistant">
          <div className="logins" role="group" aria-label="Log in as">
            {LOGINS.map((l) => (
              <button key={l.id} aria-pressed={l.id === viewerId} onClick={() => setViewerId(l.id)}>
                <b>{graph.person(l.id).name}</b><span>{l.role}</span>
              </button>
            ))}
          </div>

          {toDecide.map((r) => (
            <div className="decide" key={r.id}>
              <p><b>{graph.person(r.employeeId).name}</b> asks for {r.days} {r.days === 1 ? 'day' : 'days'} of {r.type} leave.</p>
              <button onClick={() => decide(r, true)}>Approve</button>
              <button className="quiet" onClick={() => decide(r, false)}>Reject</button>
            </div>
          ))}

          <div className="chat" aria-live="polite">
            {!chat.length && <p className="empty">You are logged in as {viewer.name}, {viewer.title}. Pick a question below or type your own.</p>}
            {chat.map((m) => (
              <article key={m.id}>
                <p className="question">{m.question}</p>
                {m.steps.map((s, i) => (
                  <div className={s.result.denied ? 'answer denied' : 'answer'} key={i}>
                    <p>{s.result.text}</p>
                    <small>{s.agent} agent, <code>{s.tool}</code>{s.result.source && `, policy: ${s.result.source}`}{s.result.denied && ', access refused'}</small>
                    {s.result.draft && <Draft request={requests.find((r) => r.id === m.id + i)} onConfirm={() => confirm(m.id + i, s.result.draft)} />}
                  </div>
                ))}
              </article>
            ))}
            <div ref={end} />
          </div>

          <div className="tries">{login.tries.map((t) => <button key={t} onClick={() => ask(t)}>{t}</button>)}</div>
          <form onSubmit={(e) => { e.preventDefault(); ask(text); }}>
            <label htmlFor="q">Your question</label>
            <input id="q" value={text} maxLength={500} onChange={(e) => setText(e.target.value)} placeholder="Who is my manager?" autoComplete="off" />
            <button>Ask</button>
          </form>
        </section>

        <section className="graph" aria-label="People graph">
          <h2>People graph</h2>
          <p>The people in the last answer are highlighted.</p>
          <OrgChart graph={graph} viewerId={viewerId} lit={lit} />
        </section>
      </main>

      <footer>
        All people and figures are made up. This page runs the rule-based agent in your browser and resets when you reload it.
        The Java version adds logins, MySQL, gRPC and an optional Gemini mode.
      </footer>
    </>
  );
}

function Draft({ request, onConfirm }) {
  if (!request) return <button className="confirm" onClick={onConfirm}>Confirm and send</button>;
  return <p className="status">{request.status === 'Pending' ? 'Sent. Log in as the manager to approve it.' : `${request.status}.`}</p>;
}
