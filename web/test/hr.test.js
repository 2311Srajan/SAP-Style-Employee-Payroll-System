import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { HrAgent, HrTools, PeopleGraph, PolicySearch, parseEmployees } from '../src/hr.js';

const read = (path) => readFileSync(new URL('../../' + path, import.meta.url), 'utf8');
const graph = new PeopleGraph(parseEmployees(read('src/main/resources/data/employees.csv')));
const policies = new PolicySearch(read('src/main/resources/data/policies.md'));

test('gives the same answers as the Java agent', () => {
  const rows = read('eval/answers.tsv').trim().split('\n').slice(1).map((l) => l.split('\t'));
  assert.equal(rows.length, 60);
  for (const [viewer, question, answer] of rows) {
    assert.equal(new HrAgent(new HrTools(graph, policies, viewer)).ask(question).text, answer, question);
  }
});
