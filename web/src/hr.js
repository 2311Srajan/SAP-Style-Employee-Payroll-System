// The browser copy of the Java core (src/main/java/com/srajan/hr/core), so the demo needs no server.
// test/hr.test.js checks that every answer is word for word the same as the Java one (eval/answers.tsv).

export function parseEmployees(csv) {
  return csv.trim().split('\n').slice(1).map((line) => {
    const c = line.trim().split(',');
    return { id: c[0], name: c[1], department: c[2], title: c[3], city: c[4], managerId: c[5] || null, basic: Number(c[6]),
      skills: c[8].split(';'), casual: Number(c[9]), sick: Number(c[10]), earned: Number(c[11]) };
  });
}

const percent = (amount, p) => Math.round((amount * p) / 100);

export function payslip(basic, days = 0) {
  const hra = percent(basic, 40), special = percent(basic, 30), gross = basic + hra + special;
  const lossOfPay = Math.round((gross * days) / 30);
  const pf = percent(Math.min(basic - Math.round((basic * days) / 30), 15000), 12);
  return { basic, hra, special, gross, days, lossOfPay, pf, net: gross - lossOfPay - pf };
}

export const rupees = (n) => '₹' + n.toLocaleString('en-IN');
const days = (n) => (n === 1 ? '1 day' : `${n} days`);
const count = (n) => (n === 1 ? '1 person' : `${n} people`);
const names = (list) => list.map((e) => e.name).join(', ');
const describe = (e) => `${e.name} (${e.title})`;

export class PeopleGraph {
  constructor(people) {
    this.people = people;
    this.byId = new Map(people.map((e) => [e.id, e]));
  }
  person(id) { return this.byId.get(id); }
  chain(id) {
    const result = [];
    for (let e = this.person(this.person(id).managerId); e; e = this.person(e.managerId)) result.push(e);
    return result;
  }
  directReports(id) { return this.people.filter((e) => e.managerId === id); }
  wholeTeam(id) {
    const result = [], queue = [id];
    while (queue.length) for (const e of this.directReports(queue.shift())) { result.push(e); queue.push(e.id); }
    return result;
  }
  manages(manager, id) { return this.chain(id).some((e) => e.id === manager); }
  find(department, city, skills) {
    return this.people.filter((e) => (!department || e.department === department) && (!city || e.city === city)
      && skills.every((s) => e.skills.includes(s)));
  }
}

const STOP = new Set(('a an and any are at by can do does for from get how i if in is it me much my need of on or our should '
  + 'the there to us we what when which will with you your').split(' '));
const SYNONYMS = { baby: 'maternity paternity birth', wife: 'paternity', appraisal: 'performance review', credited: 'paid payday', wfh: 'work home' };
const words = (text) => text.toLowerCase().split(/[^a-z0-9]+/).filter(Boolean);
const stem = (t) => (t.length > 5 && t.endsWith('ing') ? t.slice(0, -3) : t.length > 3 && t.endsWith('s') && !t.endsWith('ss') ? t.slice(0, -1) : t);
const terms = (text) => words(text).filter((t) => !STOP.has(t)).map(stem);

export class PolicySearch {
  constructor(markdown) {
    this.docs = markdown.split(/^## /m).filter((b) => b.trim()).map((block) => {
      const end = block.indexOf('\n'), title = block.slice(0, end).trim(), text = block.slice(end).trim();
      return { title, text, terms: [...terms(text), ...terms(title), ...terms(title), ...terms(title)] };
    });
    this.average = this.docs.reduce((n, d) => n + d.terms.length, 0) / this.docs.length;
  }
  search(question) {
    const query = new Set(terms(question + ' ' + words(question).map((w) => (Object.hasOwn(SYNONYMS, w) ? SYNONYMS[w] : '')).join(' ')));
    let best = null, bestScore = 2;
    for (const doc of this.docs) {
      let score = 0;
      for (const term of query) {
        const tf = doc.terms.filter((t) => t === term).length;
        if (!tf) continue;
        const df = this.docs.filter((d) => d.terms.includes(term)).length;
        const idf = Math.log(1 + (this.docs.length - df + 0.5) / (df + 0.5));
        score += (idf * tf * 2.2) / (tf + 1.2 * (0.25 + (0.75 * doc.terms.length) / this.average));
      }
      if (score > bestScore) { bestScore = score; best = doc; }
    }
    return best;
  }
}

const ok = (text, more) => ({ text, denied: false, source: null, draft: null, about: [], ...more });
const no = (text) => ok(text, { denied: true });

/** Every tool checks the viewer, who comes from the login and never from the question. */
export class HrTools {
  constructor(graph, policies, viewerId) {
    Object.assign(this, { graph, policies, viewer: graph.person(viewerId) });
    this.hr = this.viewer.department === 'People';
  }
  self(e) { return e.id === this.viewer.id; }
  payslip(id, lop) {
    const e = this.graph.person(id);
    if (!this.self(e) && !this.hr) return no(`I can't show ${e.name}'s pay. Only that person and the People team can see it.`);
    if (lop > 30) return ok('Loss of pay can be at most 30 days in a month.');
    const p = payslip(e.basic, lop);
    const cut = lop ? `, minus ${rupees(p.lossOfPay)} for ${days(lop)} of loss of pay` : '';
    return ok(`${e.name}'s net pay is ${rupees(p.net)} a month: basic ${rupees(p.basic)} + HRA ${rupees(p.hra)} + special allowance ${rupees(p.special)} = gross ${rupees(p.gross)}, minus PF ${rupees(p.pf)}${cut}.`, { about: [e.id] });
  }
  payrollCost(department) {
    if (!this.hr) return no("I can't show payroll totals. Only the People team can see them.");
    const group = this.graph.find(department, null, []);
    const gross = group.reduce((n, e) => n + payslip(e.basic).gross, 0);
    return ok(`${department || 'The company'} has ${count(group.length)} with a total gross payroll of ${rupees(gross)} a month.`, { about: group.map((e) => e.id) });
  }
  leaveBalance(id, type) {
    const e = this.graph.person(id);
    if (!this.self(e) && !this.hr && !this.graph.manages(this.viewer.id, id)) {
      return no(`I can't show ${e.name}'s leave. Only that person, their managers and the People team can see it.`);
    }
    const who = this.self(e) ? 'You have' : `${e.name} has`;
    const text = type ? `${who} ${days(e[type])} of ${type} leave left.`
      : `${who} ${days(e.casual)} of casual, ${days(e.sick)} of sick and ${days(e.earned)} of earned leave left.`;
    return ok(text, { about: [id] });
  }
  draftLeave(type, n) {
    if (n < 1) return ok('Tell me how many days you need.');
    const left = this.viewer[type];
    if (n > left) return ok(`You asked for ${days(n)} but have only ${days(left)} of ${type} leave left, so I did not draft a request. The other ${days(n - left)} would be loss of pay.`);
    const boss = this.graph.person(this.viewer.managerId);
    return ok(`I made a draft for ${days(n)} of ${type} leave. Confirm it to send it to ${boss ? boss.name : 'the People team'}.`, { draft: { employeeId: this.viewer.id, type, days: n } });
  }
  reportingLine(id, whole) {
    const e = this.graph.person(id), chain = this.graph.chain(id);
    if (!chain.length) return ok(`${e.name} does not report to anyone.`);
    const shown = whole ? chain : chain.slice(0, 1);
    return ok(`${this.self(e) ? 'You report' : `${e.name} reports`} to ${shown.map(describe).join(', then ')}.`, { about: [id, ...shown.map((p) => p.id)] });
  }
  team(id) {
    const e = this.graph.person(id), direct = this.graph.directReports(id), who = this.self(e) ? 'you' : e.name;
    if (!direct.length) return ok(`Nobody reports to ${who}.`);
    const all = this.graph.wholeTeam(id);
    return ok(`${direct.length === 1 ? '1 person reports' : `${direct.length} people report`} to ${who}: ${names(direct)}. The whole team, including indirect reports, is ${count(all.length)}.`, { about: [id, ...all.map((p) => p.id)] });
  }
  findPeople(department, city, skills) {
    const found = this.graph.find(department, city, skills);
    const filter = (skills.length ? ` with ${skills.join(' and ')}` : '') + (department ? ` in ${department}` : '') + (city ? ` in ${city}` : '');
    return ok(found.length ? `I found ${count(found.length)}${filter}: ${names(found)}.` : `I found nobody${filter}.`, { about: found.map((e) => e.id) });
  }
  headcount(department) {
    const counts = {};
    for (const e of this.graph.people) counts[e.department] = (counts[e.department] || 0) + 1;
    if (department) return ok(`${department} has ${count(counts[department] || 0)}.`, { about: this.graph.find(department, null, []).map((e) => e.id) });
    return ok(`The company has ${count(this.graph.people.length)}: ${Object.keys(counts).sort().map((d) => `${d} ${counts[d]}`).join(', ')}.`);
  }
  profiles(ids) {
    return ok(ids.map((id) => this.graph.person(id)).map((e) => `${e.name} is ${e.title} in ${e.department}, ${e.city}. Skills: ${e.skills.join(', ')}.`).join(' '), { about: ids });
  }
  searchPolicy(question) {
    const s = this.policies.search(question);
    return s ? ok(s.text, { source: s.title }) : ok("I couldn't find that in the HR policies. Please ask the People team.");
  }
}

const HINGLISH = { meri: 'my', mera: 'my', mere: 'my', mujhe: 'my', kitni: 'how many', kitna: 'how many', kitne: 'how many', chhutti: 'leave',
  chutti: 'leave', chhuttiyan: 'leave', bachi: 'left', bacha: 'left', kaun: 'who', kab: 'when', tankhwah: 'salary', hai: '', hain: '' };
const LEAVE_WORD = /\b(leaves?|days? off|time off)\b/, LEAVE_ACTION = /\b(apply|book|request|take|need|want)\b/;
const LEAVE_BALANCE = /\b(left|remaining|balance|have|has|how many|still)\b/;
const PAY = /\b(salary|salaries|payslips?|pay slip|payroll|net pay|gross|take home|pf|ctc|my pay|deductions?)\b/;
const RULE = /\b(when|date|policy|carry|paid out|note|approval|approve[sd]?|revision|credited|allowed)\b/;
const PEOPLE = /\b(managers?|reports? to|reporting|above me|direct team|my team|org chart|who|anyone|which team|which department|headcount|how many people|find people)\b/;

const escape = (s) => s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
const has = (q, text) => new RegExp(`(?<![a-z0-9])${escape(text.toLowerCase())}(?![a-z0-9])`).test(q);
const unique = (list) => [...new Set(list)];

function normalise(text) {
  return text.toLowerCase().replaceAll('’', "'").replace(/[^a-z0-9'.+ -]/g, ' ').trim().split(/\s+/)
    .map((w) => (Object.hasOwn(HINGLISH, w) ? HINGLISH[w] : w)).join(' ').replace(/\s+/g, ' ').trim();
}

/** A supervisor splits the question and gives each part to one specialist agent. */
export class HrAgent {
  constructor(tools) { this.tools = tools; this.people = tools.graph.people; }

  ask(question) {
    const parts = question.split(/,?\s+and\s+(?=(?:who|what|when|how|does|do|is|can|on which|which)\b)/i).filter((p) => p.trim());
    const steps = (parts.length ? parts : [question]).map((p) => this.handle(p));
    return { text: steps.map((s) => s.result.text).join(' '), steps };
  }

  handle(part) {
    const q = normalise(part), t = this.tools, named = this.named(q);
    const m = q.match(/\b(\d{1,3})\b/), number = m ? Number(m[1]) : null;
    const leave = LEAVE_WORD.test(q), rule = RULE.test(q), pay = PAY.test(q);
    const type = ['casual', 'sick', 'earned'].find((x) => has(q, x));
    const step = (agent, tool, result) => ({ agent, tool, result });
    const target = named.length ? named[0].id : t.viewer.id;

    if (leave && number !== null && LEAVE_ACTION.test(q) && !pay && !rule) return step('leave', 'draft_leave', t.draftLeave(type || 'casual', number));
    if ((pay && !rule) || (q.includes('loss of pay') && number !== null)) {
      const department = this.department(q);
      if (!named.length && (department || q.includes('payroll'))) return step('payroll', 'payroll_cost', t.payrollCost(department));
      if (named.length > 1) return step('people', 'profiles', t.profiles(named.map((e) => e.id)));
      return step('payroll', 'payslip', t.payslip(target, number !== null && q.includes('day') ? number : 0));
    }
    if (q.includes('my manager') || (PEOPLE.test(q) && !rule) || (!leave && !rule && this.skills(q).length)) {
      const department = this.department(q), city = this.city(q), skills = this.skills(q);
      if (/\b(headcount|how many people)\b/.test(q)) return step('people', 'headcount', t.headcount(department));
      if (/\b(reports? to me|my team|direct team|direct reports)\b/.test(q)) return step('people', 'team', t.team(target));
      if (/\b(managers?|reports? to|reporting|above)\b/.test(q)) {
        if (q.startsWith('who reports to') && named.length) return step('people', 'team', t.team(target));
        return step('people', 'reporting_line', t.reportingLine(target, /\b(reporting line|chain|to the top|above)\b/.test(q)));
      }
      if (named.length) return step('people', 'profiles', t.profiles(named.map((e) => e.id)));
      if (skills.length || department || city) return step('people', 'find_people', t.findPeople(department, city, skills));
      return step('policy', 'search_policy', t.searchPolicy(q));
    }
    if (leave && !rule && (LEAVE_BALANCE.test(q) || named.length)) return step('leave', 'leave_balance', t.leaveBalance(target, type));
    return step('policy', 'search_policy', t.searchPolicy(q));
  }

  named(q) {
    const full = this.people.filter((e) => has(q, e.name));
    return full.length ? full : this.people.filter((e) => has(q, e.name.split(' ')[0]));
  }
  department(q) {
    if (has(q, 'engineers')) return 'Engineering';
    return unique(this.people.map((e) => e.department)).find((d) => (d === 'People' ? /\b(people (team|department)|hr)\b/.test(q) : has(q, d))) || null;
  }
  city(q) { return unique(this.people.map((e) => e.city)).find((c) => has(q, c)) || null; }
  skills(q) { return unique(this.people.flatMap((e) => e.skills)).filter((s) => s !== 'Payroll' && s !== 'HR Policy' && has(q, s)); }
}
