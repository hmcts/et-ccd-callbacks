const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');

const jurisdictions = [
  ['england-wales', 'ET_EnglandWales', 'ET_EnglandWales_Multiple', 'englandwales'],
  ['scotland', 'ET_Scotland', 'ET_Scotland_Multiple', 'scotland'],
];

const GROUP_TAG = '<p class="govuk-!-margin-top-4"><strong class="govuk-tag">Group Claim</strong></p>';
const LEAD_GROUP_TAG =
  '<p class="govuk-!-margin-top-4"><strong class="govuk-tag">Group Claim - Lead Claim</strong></p>';
const LINK_HEADING =
  '<span class="govuk-caption-m govuk-!-font-weight-bold govuk-!-margin-bottom-4">' +
  'View the group claim. Multiple reference: ${multipleReferenceLinkMarkUp}</span>';

const loadRows = (jurisdiction, sheet, production) => {
  const directory = path.resolve(__dirname, '../../jurisdictions', jurisdiction, 'json', sheet);
  return fs
    .readdirSync(directory)
    .filter(file => file.endsWith('.json'))
    .filter(file => !file.endsWith(production ? '-nonprod.json' : '-prod.json'))
    .flatMap(file => JSON.parse(fs.readFileSync(path.join(directory, file), 'utf8')));
};

const expandAccessControl = rows =>
  rows.flatMap(row => {
    if (Array.isArray(row.AccessControl)) {
      const { AccessControl, ...rest } = row;
      return AccessControl.flatMap(entry =>
        entry.UserRoles.map(UserRole => ({ ...rest, UserRole, CRUD: entry.CRUD }))
      );
    }
    if (Array.isArray(row.UserRoles)) {
      const { UserRoles, ...rest } = row;
      return UserRoles.map(UserRole => ({ ...rest, UserRole }));
    }
    return [row];
  });

const filterByCaseType = (rows, caseType) =>
  rows.filter(row => (row.CaseTypeID || row.CaseTypeId) === caseType);

for (const [jurisdiction, singleCaseType, multipleCaseType, roleSuffix] of jurisdictions) {
  const bannerIds = ['multipleLeadClaim', 'multipleStayedCase', 'multipleNotStayedCase'];

  test(`${jurisdiction} production: group claim banner fields remain non-production only`, () => {
    const fields = loadRows(jurisdiction, 'CaseField', true);
    const tabs = loadRows(jurisdiction, 'CaseTypeTab', true);
    const fieldAuths = loadRows(jurisdiction, 'AuthorisationCaseField', true);

    for (const id of bannerIds) {
      assert.equal(
        fields.filter(row => row.ID === id).length,
        0
      );
      assert.equal(
        tabs.filter(row => row.CaseFieldID === id).length,
        0
      );
      assert.equal(
        fieldAuths.filter(row => row.CaseFieldID === id).length,
        0
      );
    }
  });

  test(`${jurisdiction} non-production: single cases in a group claim show styled Group Claim tags and shell has none`, () => {
    const fields = loadRows(jurisdiction, 'CaseField', false);
    const tabs = loadRows(jurisdiction, 'CaseTypeTab', false);
    const fieldAuths = loadRows(jurisdiction, 'AuthorisationCaseField', false);

    const singleFields = filterByCaseType(fields, singleCaseType);
    const leadField = singleFields.find(row => row.ID === 'multipleLeadClaim');
    const stayedField = singleFields.find(row => row.ID === 'multipleStayedCase');
    const notStayedField = singleFields.find(row => row.ID === 'multipleNotStayedCase');

    assert.equal(leadField.Label, `${LEAD_GROUP_TAG}${LINK_HEADING}`);
    assert.ok(!leadField.Label.includes('This case is assigned as the lead case in a group claim'));
    assert.equal(
      stayedField.Label,
      `${GROUP_TAG}<h1>STAYED CASE</h1><p>This case is stayed and linked to a group claim</p>${LINK_HEADING}`
    );
    assert.equal(notStayedField.Label, `${GROUP_TAG}${LINK_HEADING}`);
    assert.ok(!notStayedField.Label.includes('This case is linked to a group claim'));

    const multipleFields = filterByCaseType(fields, multipleCaseType);
    for (const id of bannerIds) {
      assert.equal(
        multipleFields.filter(row => row.ID === id).length,
        0
      );
    }

    const singleTabRows = filterByCaseType(tabs, singleCaseType).filter(
      row => row.TabID === 'CaseOverview'
    );
    assert.equal(
      singleTabRows.find(row => row.CaseFieldID === 'multipleLeadClaim').FieldShowCondition,
      'caseType="Multiple" AND leadClaimant="Yes"'
    );
    assert.equal(
      singleTabRows.find(row => row.CaseFieldID === 'multipleStayedCase').FieldShowCondition,
      'caseType="Multiple" AND batchCaseStayed="Yes"'
    );
    assert.equal(
      singleTabRows.find(row => row.CaseFieldID === 'multipleNotStayedCase').FieldShowCondition,
      'caseType="Multiple" AND batchCaseStayed!="Yes" AND leadClaimant="No"'
    );

    const expectedRoles = [
      `caseworker-employment-${roleSuffix}`,
      `caseworker-employment-etjudge-${roleSuffix}`,
      'caseworker-employment-api',
      'caseworker-employment-legalrep-solicitor',
    ].sort();
    for (const id of bannerIds) {
      const rawAuths = filterByCaseType(fieldAuths, singleCaseType).filter(
        row => row.CaseFieldID === id
      );
      assert.equal(rawAuths.length, 1);
      assert.ok(Array.isArray(rawAuths[0].AccessControl));
      const auths = expandAccessControl(rawAuths);
      assert.deepEqual(
        auths.map(row => row.UserRole).sort(),
        expectedRoles
      );
      assert.ok(auths.every(row => row.CaseTypeId === singleCaseType && row.CRUD === 'R'));
    }
  });
}

test('england-wales and scotland have identical normalised group claim banner definitions', () => {
  const bannerIds = new Set(['multipleLeadClaim', 'multipleStayedCase', 'multipleNotStayedCase']);
  const normalise = (rows, jurName, jurRole) =>
    rows
      .filter(row => bannerIds.has(row.ID) || bannerIds.has(row.CaseFieldID))
      .map(row =>
        JSON.parse(
          JSON.stringify(row)
            .replaceAll(`ET_${jurName}`, 'ET_<JUR>')
            .replaceAll(`-${jurRole}`, '-<jur>')
        )
      )
      .sort((left, right) => JSON.stringify(left).localeCompare(JSON.stringify(right)));

  for (const sheet of ['CaseField', 'CaseTypeTab', 'AuthorisationCaseField']) {
    const ew = normalise(loadRows('england-wales', sheet, false), 'EnglandWales', 'englandwales');
    const sc = normalise(loadRows('scotland', sheet, false), 'Scotland', 'scotland');
    assert.deepEqual(sc, ew, `Parity mismatch on ${sheet}`);
  }
});
