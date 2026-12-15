const assert = require('assert');
const XlsxPopulate = require('xlsx-populate');
const moment = require('moment');

// SpreadsheetConvert
//   A class to export the contents of an existing CCD definition xlsx
//   each sheet in the spreadsheet can be exported as a json file
class SpreadsheetConvert {

  constructor (filename) {
    this.filename = filename;
    this.workbook = null;
    this.sheets = [];
  }

  async loadAsync () {
    this.workbook = await XlsxPopulate.fromFileAsync(this.filename);
    assert(this.workbook, 'could not load ' + this.filename);
    this.sheets = this.workbook.sheets().map(sheet => sheet.name());
  }

  async sheet2Json (sheetName) {
    if (!this.workbook) {
      await this.loadAsync();
    }
    const worksheet = this.workbook.sheet(sheetName);
    assert(worksheet, 'sheet named \'' + sheetName + '\' does not exist in ' + this.filename);

    const usedRange = worksheet.usedRange();
    if (!usedRange) {
      return [];
    }

    const endRow = usedRange.endCell().rowNumber();
    const endCol = usedRange.endCell().columnNumber();
    if (endRow < 4) {
      return [];
    }

    const rows = worksheet.range(3, 1, endRow, endCol).value();
    const headers = rows[0];
    const result = [];

    for (let rowIdx = 1; rowIdx < rows.length; rowIdx++) {
      const row = rows[rowIdx];
      const record = {};
      for (let colIdx = 0; colIdx < headers.length; colIdx++) {
        const header = headers[colIdx];
        const rawVal = row[colIdx];
        if (header !== undefined && header !== null && header !== '' && rawVal !== undefined && rawVal !== null) {
          record[header] = (typeof rawVal === 'object' && typeof rawVal.text === 'function')
            ? rawVal.text()
            : rawVal;
        }
      }
      if (Object.keys(record).length > 0) {
        result.push(record);
      }
    }

    return result;
  }

  allSheets () {
    return this.sheets;
  }
}

//  SpreadsheetBuilder
//    A class to update the contents of an existing xlsx
class SpreadsheetBuilder {

  constructor (filename) {
    this.filename = filename;
  }

  updateSheetDataJson (sheetName, json) {
    const sheet = this.workbook.sheet(sheetName);
    if (!sheet) {
      console.warn(`  ⚠️  Skipping ${sheetName}.json - no corresponding sheet template found`);
      return;
    }
    const headers = sheet.range('A3:AZ3').value()[0].filter(el => !!el);
    if (json.length > 0) {
      const table = json.map(record => {
        return headers.map(key => {
          const data = record[key];
          return data || data === 0 ? data : null;
        });
      });
      sheet.cell('A4').value(table);
    }
  }

  allSheets () {
    return this.workbook.sheets();
  }

  async loadAsync () {
    this.workbook = await XlsxPopulate.fromFileAsync(this.filename);
  }

  saveAsAsync (newFilename) {
    return this.workbook.toFileAsync(newFilename);
  }
}

const dateFormat = 'DD/MM/YYYY';

class JsonHelper {

  static convertPropertyValueDateToString (propertyName, json) {
    json.forEach(obj => {
      if (obj[propertyName]) {
        const date = moment(XlsxPopulate.numberToDate(obj[propertyName]));
        obj[propertyName] = date.format(dateFormat);
      }
    });
  }

  static convertPropertyValueStringToDate (propertyName, json) {
    json.forEach(obj => {
      if (obj[propertyName]) {
        const dateString = obj[propertyName];
        const date = moment(dateString, dateFormat).toDate();
        obj[propertyName] = XlsxPopulate.dateToNumber(date);
      }
    });
  }

  static stringify (json) {
    return JSON.stringify(json, null, 2);
  }

}

module.exports = { SpreadsheetBuilder, SpreadsheetConvert, JsonHelper };
