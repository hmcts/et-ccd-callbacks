import { BasePage } from "./basePage.js";
import { BrowserContext, expect, Locator, Page } from '@playwright/test';
import { CaseEvent } from '../config/index.js';
import { Tab, TabContentItem } from '../types/index.js';
import { FileTree } from '../types/index.js';

export class CaseDetailsPage extends BasePage {

  private readonly goButton: Locator;
  private readonly selectNextStepDropDown: Locator;

  constructor(page: Page) {
    super(page);
    this.goButton = page.locator(`//button[text()='Go']`);
    this.selectNextStepDropDown = page.getByLabel('Next step');
  }

  async addVPCaseFlag() {
    await this.page.locator('text=Managing Office').waitFor({ state: 'visible' });
    await this.page.locator('#allocatedOffice').selectOption('1: Glasgow');
    await this.clickContinue();
    await this.page.locator('text=Single or Multiple').waitFor({ state: 'visible' });
    await this.clickContinue();
    await this.page.locator('text=Speak to VP (Optional)').waitFor({ state: 'visible' });
    await this.page.locator('#additionalCaseInfo_interventionRequired_Yes').scrollIntoViewIfNeeded();
    await this.page.locator('#additionalCaseInfo_interventionRequired_Yes').click();
    await this.clickContinue();
    await this.page.locator('text=Check your answers').waitFor({ state: 'visible' });
    await this.clickSubmitButton();

    await expect(this.page.getByRole('tab', { name: 'Case Details' })).toBeVisible();
    await expect(this.page.getByText('SPEAK TO VP', { exact: true })).toBeVisible();
  }

  async checkHasBeenCreated(event: CaseEvent) {
    await expect(this.page.locator('//div[@class="alert-message"]')).toBeVisible();
    const successMessage = this.page.getByText(`has been updated with event: ${event.listItem}`);
    await expect(successMessage).toBeVisible();
  }

  async assertTabData(tabs: Tab[]) {
    for (const tab of tabs) {
      await this.assertTabHeader(tab.tabName, tab.tabContent[0]);
      // Wait for the first content item to be attached (visible in DOM)
      const firstContent = tab.tabContent[0];
      if (firstContent) {
        const text = typeof firstContent === 'string' ? firstContent : firstContent.tabItem;
        const exact = typeof firstContent === 'object' ? (firstContent.exact ?? true) : true;
        await this.page.getByText(text, { exact }).first().waitFor({ state: 'attached', timeout: 5000 });
      }
      await this.assertTabContent(tab.tabContent);
      if (tab.excludedContent) {
        await this.assertExcludedContent(tab.excludedContent);
      }
    }
  }

  private async assertTabHeader(tabName: string, firstContent?: TabContentItem): Promise<void> {
    // const tabHeader = this.getTabHeader(tabName);
    // // Wait for the tab header to be visible and enabled before clicking
    // await tabHeader.waitFor({ state: 'visible' });
    // await expect(tabHeader).toBeEnabled();
    await this.navigateToTab(tabName);
  }

  /**
   * Asserts that each item in the provided tab content array is visible and, if applicable, contains the expected value.
   *
   * The function supports both string and object tab content items. For string items, it checks visibility.
   * For object items, it checks both visibility and that the corresponding value cell contains the expected text.
   *
   * The `tabItemCount` record is used to track the number of times each unique tab item key has been processed.
   * This allows the function to correctly select the nth visible instance of a tab item when the same label appears multiple times,
   * ensuring assertions are made against the correct DOM element.
   * Tab array items should be in right order, as they are displayed in the UI.
   */
  private async assertTabContent(tabContent: TabContentItem[]): Promise<void> {
    const tabItemCount: Record<string, number> = {};
    for (const content of tabContent) {
      let tabKey: string;
      let position: number;

      if (typeof content === 'string') {
        tabKey = content;
        position = tabItemCount[tabKey] ?? 0;
        tabItemCount[tabKey] = position + 1;
      } else {
        tabKey = content.tabItem;
        // Use explicit position if provided, otherwise use counting logic
        if (typeof content.position === 'number') {
          position = content.position;
        } else {
          position = tabItemCount[tabKey] ?? 0;
          tabItemCount[tabKey] = position + 1;
        }
      }

      if (typeof content === 'string') {
        const tabItem = await this.getVisibleTabContent(content, position);
        await expect(tabItem).toBeVisible();
      } else {
        const tabItem = await this.getVisibleTabContent(content.tabItem, position, content.exact ?? true);
        await expect(tabItem).toBeVisible();

        const tabValue = tabItem.locator('xpath=../following-sibling::td[1]');
        if (content.clickable) {
          await tabItem.click();
          await this.page.waitForLoadState();
        }

        const expectedValues = content.value.split('|').map(v => v.trim());
        for (let i = 0; i < expectedValues.length; i++) {
          if (!expectedValues[i]) continue; // Skip empty or blank expected values
          const tabValue = tabItem.locator(
            `xpath=following-sibling::*[self::td or self::th][${i + 1}] | ancestor::*[self::td or self::th or self::tr][1]/following-sibling::*[self::td or self::th][${i + 1}]`
          );
          if (!content.exact) {
            await expect(tabValue).toContainText(expectedValues[i]);
          } else {
            await expect(tabValue).toHaveText(expectedValues[i]);
          }
        }
      }
    }
  }

  private async assertExcludedContent(excludedContent: string[]): Promise<void> {
    for (const excluded of excludedContent) {
      const tabItem = this.page.getByText(excluded, { exact: true }); // Locate the element directly
      await expect(tabItem).not.toBeVisible(); // Assert that it is not visible
    }
  }

  /**
   * Returns the `Locator` for the nth visible element matching the given text content.
   *
   * @param content - The exact text to match in the DOM.
   * @param position - The zero-based index of the visible element to return (default is 0).
   * @returns A Playwright `Locator` for the requested visible element.
   * @throws Error if no visible element is found at the specified position.
   *
   * Logic:
   * 1. Finds all elements matching the exact text.
   * 2. If only one match and position is 0, returns it directly.
   * 3. Otherwise, iterates through all matches, counting only those that are visible.
   * 4. Returns the element at the requested visible position.
   * 5. Throws an error if the requested visible position does not exist.
   */
  private async getVisibleTabContent(content: string, position: number = 0, exact: boolean = true): Promise<Locator> {
    // active tab area
    const activeTabContent = this.page.locator('mat-tab-body.mat-mdc-tab-body-active[aria-hidden="false"]');
    await expect(activeTabContent).toBeVisible();

    const locator = activeTabContent.getByText(content, { exact });
    // Wait for at least one matching element to be attached
    await locator.first().waitFor({ state: 'attached', timeout: 10000 }).catch(() => {});
    const count = await locator.count();

    if (count === 0) {
      throw new Error(`No element found for content: ${content}`);
    }

    let visibleIndex = 0;
    for (let i = 0; i < count; i++) {
      const element = locator.nth(i);
      // Wait for each element to be attached before checking visibility
      await element.waitFor({ state: 'attached', timeout: 10000 }).catch(() => {});
      if (await element.isVisible()) {
        if (visibleIndex === position) {
          return element;
        }
        visibleIndex++;
      }
    }
    throw new Error(`No visible element found for content: ${content} at position: ${position}`);
  }

  async validateFileTree(
    tree: FileTree,
    parentPath: string[] = [],
    parentLocator: Locator | null = null,
    errors: string[] = []
  ) {
    const heading = this.page.getByRole('heading', { name: 'Case file', level: 2 });
    if (!(await heading.isVisible())) {
      let paginationBeforeButton = this.page.locator('.mat-mdc-tab-header-pagination.mat-mdc-tab-header-pagination-before:not(.mat-mdc-tab-header-pagination-disabled)')
      while (await paginationBeforeButton.count() > 0) {
        await paginationBeforeButton.click();
        paginationBeforeButton = this.page.locator('.mat-mdc-tab-header-pagination.mat-mdc-tab-header-pagination-before:not(.mat-mdc-tab-header-pagination-disabled)')
      }
      const caseFileViewButton = this.page.getByRole('tab', { name: 'Case File View', exact: false });
      await caseFileViewButton.click();
      await expect(heading).toBeVisible();
    }
    for (const node of tree) {
      const currentPath = [...parentPath, node.label];
      if (node.type === 'folder') {
        try {
          const folderLocator = (parentLocator ?? this.page).locator('.node__name--folder').getByText(node.label, { exact: true });
          await folderLocator.click();
          const folderNode = folderLocator.locator('xpath=ancestor::cdk-nested-tree-node[1]');
          await expect(folderNode).toHaveAttribute('aria-expanded', 'true');
          if (node.children && node.children.length > 0) {
            await this.validateFileTree(node.children, currentPath, folderNode, errors);
          }
        } catch (e) {
          errors.push(`Folder not found or not clickable: ${currentPath.join(' / ')}\n${e}`);
        }
      } else if (node.type === 'file') {
        try {
          const fileLocator = (parentLocator ?? this.page).locator('.node-name-document').getByText(node.label, { exact: true });
          await expect(fileLocator).toBeVisible();
          await fileLocator.click();
          if (node.contentSnippets) {
            for (const snippet of node.contentSnippets) {
              try {
                const pdfContainer = this.page.locator('.pdfViewer');
                const pdfTextLocator = pdfContainer.locator('span[role="presentation"]', { hasText: snippet });
                const containerHandle = await pdfContainer.elementHandle();
                const snippetHandle = await pdfTextLocator.elementHandle();
                if (containerHandle && snippetHandle) {
                  await this.page.evaluate(
                    ([container, element]) => {
                      (element as HTMLElement).scrollIntoView({ block: 'center' });
                    },
                    [containerHandle, snippetHandle]
                  );
                }
                await expect(pdfTextLocator).toBeVisible();
              } catch (e) {
                errors.push(`Snippet not found in file "${node.label}" in folder "${parentPath.join(' / ')}": ${snippet}\n${e}`);
              }
            }
          }
        } catch (e) {
          errors.push(`File not found or not visible: ${currentPath.join(' / ')}\n${e}`);
        }
      }
    }
    if (parentPath.length === 0 && errors.length > 0) {
      throw new Error('File tree validation errors:\n' + errors.join('\n\n'));
    }
  }

  async navigateToTab(tabName: string): Promise<void> {
    await this.page.waitForLoadState('load', { timeout: 5000 });
    await this.page.waitForTimeout(2500); // Allow time for tab headers to render

    const tabs = this.page.locator("//div[@role='tab']");
    let totalTabs = await tabs.count();
    const getTabNames = async(): Promise<string[]> => {
      await tabs.first().waitFor({ state: 'attached', timeout: 5000 });

      totalTabs = await tabs.count();
      const tabNames: string[] = [];

      for (let i = 0; i < totalTabs; i++) {
        const name = ((await tabs.nth(i).textContent()) ?? '')
          .replace(/\s+/g, ' ')
          .trim();
        tabNames.push(name);
      }

      return tabNames;
    }

    let tabNames = await getTabNames();

    let targetIndex = tabNames.indexOf(tabName);
    if (targetIndex === -1) {
      throw new Error(`Tab \"${tabName}\" not found in tab list: [${tabNames.join(', ')}]`);
    }

    const tryClickTargetTab = async(): Promise<boolean> => {
      try {
        let targetTab = tabs.nth(targetIndex);

        if ((await targetTab.textContent())?.trim() !== tabName) {
          tabNames = await getTabNames();
          targetIndex = tabNames.indexOf(tabName);
          expect(
            targetIndex,
            `Expected tab "${tabName}" to be present after reloading tab names. Current tabs: [${tabNames.join(', ')}]`
          ).toBeGreaterThanOrEqual(0);
          // Update the targetTab locator to the new index after reloading tab names
          targetTab = tabs.nth(targetIndex);
        }

        await targetTab.click({ trial: true, timeout: 2000 });
        await targetTab.click();
        await expect(targetTab).toHaveAttribute('aria-selected', 'true');
        console.log('Clicked on tab: ' + tabName);
        return true;
      } catch {
        return false;
      }
    };

    const getVisibleRange = async(): Promise<{ first: number; last: number }> => {
      let first = -1;
      let last = -1;

      for (let i = 0; i < totalTabs; i++) {
        if (await tabs.nth(i).isVisible()) {
          if (first === -1) {
            first = i;
          }
          last = i;
        }
      }

      return { first, last };
    };

    const paginateAndClick = async(direction: 'before' | 'after'): Promise<boolean> => {
      const paginationButton = this.page.locator(
        `.mat-mdc-tab-header-pagination.mat-mdc-tab-header-pagination-${direction}:not(.mat-mdc-tab-header-pagination-disabled)`
      );

      for (let step = 0; step < totalTabs; step++) {
        if (await tryClickTargetTab()) {
          return true;
        }

        if (await paginationButton.count() === 0) {
          break;
        }

        await paginationButton.first().click();
        await this.page.waitForTimeout(100);
      }

      return tryClickTargetTab();
    };

    if (await tryClickTargetTab()) {
      await this.auditIfEnabled(`CaseDetailsPage - navigateToTab - ${tabName}`);
      return;
    }

    // isVisible() does not account for tabs scrolled out of the tab header, so a tab inside the
    // "visible" range can still need paginating to. Try the likelier direction first, then the other.
    const { last } = await getVisibleRange();
    const directions: Array<'before' | 'after'> = last !== -1 && targetIndex > last
      ? ['after', 'before']
      : ['before', 'after'];

    for (const direction of directions) {
      if (await paginateAndClick(direction)) {
        await this.auditIfEnabled(`CaseDetailsPage - navigateToTab - ${tabName}`);
        return;
      }
    }

    throw new Error(`Not able to navigate to Tab ${tabName}`);
  }

  async selectNextEvent(event: CaseEvent, navigate: boolean = true) {
    const maxRetries = 5;
    for (let attempt = 1; attempt <= maxRetries; attempt++) {
      if (!process.env.CI) console.log(`Trying at ${attempt}`);
      await this.page.waitForLoadState();
      await this.goButton.isVisible();
      await expect(this.selectNextStepDropDown).toBeVisible();
      await this.selectNextStepDropDown.selectOption(event.listItem);
      if (attempt === 3) { // if go button click fails multiple times, reload the page
        await this.page.reload();
        await this.page.waitForLoadState();
        await this.goButton.isVisible();
        await this.selectNextStepDropDown.selectOption(event.listItem);
      }
      await this.goButton.click({ clickCount: 2, force: true });
      if(navigate) {
        try {
          await this.waitForSpinner();
          console.log(this.page.url());
          await this.page.waitForURL(`**/${event.ccdCallback}/**`, { timeout: 10000 });
          await this.auditIfEnabled(`CaseDetailsPage - selectNextEvent - ${event.listItem}`);
          return;
        } catch (e) {
          if (attempt === maxRetries) throw e;
        }
      } else {
        return;
      }
    }
  }

  async verifyAndClickLinkInTab(referralText: string) {
    const elements = await this.page.locator('markdown p a').allTextContents();
    expect(elements).toContain(referralText);
    await this.page.getByText(referralText).click();
  }

  async assertDocumentSnippet(documentNameLink: string, snippet: string[], context: BrowserContext) {
    await this.page.waitForLoadState('load');
    const documentLink = this.page.getByRole('button', { name: documentNameLink });
    await expect(documentLink).toBeVisible();
    const [newPage] = await Promise.all([
      context.waitForEvent('page'),
      documentLink.click(),
    ]);

    await newPage.waitForLoadState('load');
    for (const text of snippet) {
      const snippetLocator = newPage.getByText(text);
      await expect(snippetLocator).toBeVisible();
    }

    await this.page.bringToFront();
    await newPage.close();
  }

  async verifyTaskPriority(taskName: string, priority: string, isPresent: boolean = true): Promise<void> {
    const priorityRow = this.page
      .locator(`//p[normalize-space()="${taskName}"]/following-sibling::dl[1]`)
      .locator('.govuk-summary-list__row', { hasText: 'Priority' });

    await expect(priorityRow).toBeVisible();

    const priorityTag = priorityRow.locator('.hmcts-badge', {
      hasText: new RegExp(`^\\s*${priority}\\s*$`, 'i'),
    });

    if (isPresent) {
      await expect(priorityTag).toBeVisible();
    } else {
      await expect(priorityTag).toBeHidden();
    }
  }
}
