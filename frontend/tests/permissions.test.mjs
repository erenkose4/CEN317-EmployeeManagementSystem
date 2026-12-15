import { test } from 'node:test';
import assert from 'node:assert/strict';
import { employeePermissions, effectiveRoles, managerCandidates } from '../src/permissions.js';

const roles = (...names) => names.map((name) => ({ name }));
const admin = { id: 1, roles: roles('EMPLOYEE', 'SYSTEM_ADMIN') };
const manager = { id: 2, roles: roles('EMPLOYEE', 'DEPARTMENT_MANAGER'), department: { id: 10, manager_id: 2 } };
const hr = { id: 3, roles: roles('EMPLOYEE', 'HR'), department: { id: 10, manager_id: 2 } };
const employee = { id: 4, roles: roles('EMPLOYEE'), department: { id: 10, manager_id: 2 } };

for (const [name, actor, target, expected] of [
  ['Admin can change HR salary', admin, hr, true],
  ['Assigned manager can change HR salary', manager, hr, true],
  ['Manager cannot change HR salary in another department', manager, { ...hr, department: { id: 20, manager_id: 5 } }, false],
  ['Manager role alone is insufficient', { ...manager, department: { id: 10, manager_id: 9 } }, hr, false],
  ['HR cannot change own salary', hr, hr, false],
  ['HR with manager role cannot change own salary', { ...hr, roles: roles('HR', 'DEPARTMENT_MANAGER'), department: { id: 10, manager_id: 3 } }, hr, false],
  ['HR cannot change peer HR salary', { ...hr, id: 5 }, hr, false],
  ['HR can still change ordinary employee salary', hr, employee, true],
  ['Manager salary permission does not include ordinary employees', manager, employee, false],
  ['Admin cannot receive salary', admin, { ...admin, id: 6 }, false],
  ['Admin plus HR roles still cannot receive salary', admin, { ...admin, roles: roles('HR', 'SYSTEM_ADMIN') }, false],
  ['Transformed employee view retains department scope', manager, { ...hr, department: 'Engineering', department_id: 10 }, true],
  ['Missing department scope grants no access', manager, { ...hr, department: undefined }, false],
]) {
  test(name, () => assert.equal(employeePermissions(actor, target).canEditSalary, expected));
}

test('Admin can edit profile and see salary history', () => {
  const result = employeePermissions(admin, hr);
  assert.equal(result.canEditProfile, true);
  assert.equal(result.canSeeSalary, true);
});
test('Manager may edit HR salary but cannot edit profile', () => {
  const result = employeePermissions(manager, hr);
  assert.equal(result.canEdit, true);
  assert.equal(result.canEditProfile, false);
  assert.equal(result.canSeeSalary, true);
});
test('Admin role removal allows entry of the required employee salary', () => {
  assert.equal(employeePermissions(admin, { ...admin, id: 6 }, ['EMPLOYEE']).canEditSalary, true);
});
test('Choosing admin role hides salary entry immediately', () => {
  assert.equal(employeePermissions(admin, employee, ['EMPLOYEE', 'SYSTEM_ADMIN']).canEditSalary, false);
});

test('Department selection includes eligible staff in both API and directory formats', () => {
  const candidate = { ...manager, department: 'Engineering', department_id: 10, is_active: true };
  const other = { ...candidate, id: 5, department_id: 20 };
  const inactive = { ...candidate, id: 6, is_active: false };
  const suspended = { ...manager, id: 7, status: 'SUSPENDED' };
  const staff = [employee, candidate, other, inactive, suspended];
  assert.deepEqual(managerCandidates(staff, 10), [candidate]);
  assert.deepEqual(managerCandidates(staff, 20), [other]);
  assert.deepEqual(managerCandidates([manager], 10), [manager]);
  assert.deepEqual(managerCandidates(staff, null), []);
});

test('An unassigned manager is selectable without gaining team access', () => {
  const candidate = { ...manager, department: { id: 10, manager_id: 8 } };
  assert.deepEqual(managerCandidates([candidate], 10), [candidate]);
  assert.deepEqual(effectiveRoles(candidate), ['EMPLOYEE']);
  assert.deepEqual(effectiveRoles(manager), ['EMPLOYEE', 'DEPARTMENT_MANAGER']);
  assert.deepEqual(effectiveRoles({ ...candidate, roles: roles('HR', 'DEPARTMENT_MANAGER') }), ['HR']);
  assert.deepEqual(effectiveRoles(admin), ['EMPLOYEE', 'SYSTEM_ADMIN']);
});
