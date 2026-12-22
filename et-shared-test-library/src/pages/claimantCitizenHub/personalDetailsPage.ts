import { expect, Locator, Page } from '@playwright/test';
import { CitizenHubPage } from './CitizenHubPage.js';
import userDetailsData from '../../../resources/payload/user-details.json' with { type: 'json' };

export class PersonalDetailsPage extends CitizenHubPage {

  private readonly personalDetailsLink: Locator;
  private readonly dobHeading: Locator;
  private readonly dobGroup: Locator;
  private readonly sexAndPreferredTitleHeading: Locator;
  private readonly homeAddressHeading: Locator;
  private readonly postCodeInput: Locator;
  private readonly selectAnAddressHeading: Locator;
  private readonly selectAddressDropdown: Locator;
  private readonly telephoneNumberHeading: Locator;
  private readonly telephoneNumberInput: Locator;
  private readonly communicationPreferenceHeading: Locator;
  private readonly formatOfContactRadioGroup: Locator;
  private readonly languageRadioGroup: Locator;
  private readonly speakingLanguageRadioGroup: Locator;
  private readonly hearingFormatHeading: Locator;
  private readonly hearingFormatQuestion: Locator;
  private readonly hearingFormatAudioOption: Locator;
  private readonly hearingFormatVideoOption: Locator
  private readonly hearingPanelPreferenceHeading: Locator;
  private readonly hearingPanelPreferenceNoPreference: Locator;
  private readonly extraSupportHeading: Locator;
  private readonly reasonableAdjustmentQuestion: Locator;
  private readonly reasonableAdjustmentNo: Locator;
  private readonly contactDetailsLink: Locator;
  private readonly representativeType: Locator;
  private readonly representativeOrgName:Locator;
  private readonly representativeName: Locator;
  private readonly claimantDetailsLink: Locator;
  private readonly claimantEmailAddressHeading: Locator;
  private readonly titlePersonalDetail:Locator;
  private readonly firstNamePersonalDetail:Locator;
  private readonly lastNamePersonalDetail:Locator;
  private readonly emailAddress:Locator;
  private readonly continueToYourSupportQuestionButton: Locator;
  private readonly iDontNeedSupportButton: Locator;


  constructor(page: Page) {
    super(page);
    this.personalDetailsLink = this.page.locator(`a[href="/dob-details?lng=en"]`);
    this.dobHeading = this.page.locator(
      'fieldset:has(legend:text-matches("date of birth", "i"))'
    );
    this.dobGroup = this.page.locator('#dobDate, #representedClaimantDateOfBirth, #additionalClaimantDob');
    this.sexAndPreferredTitleHeading = this.page.getByRole('heading', {
      name: /^(Sex and preferred title|Claimant's sex and preferred title)$/
    });
    this.homeAddressHeading = this.page.getByRole('heading', {
      name: /address/i,
    });
    this.postCodeInput = this.page.locator('#addressEnterPostcode, #representativeEnterPostcode, #representedClaimantEnterPostcode, #postCodeInput, #additionalClaimantEnterPostcode');
    this.selectAnAddressHeading = this.page.getByRole('heading', { name: 'Select an address' });
    this.selectAddressDropdown = this.page.locator('#addressAddressTypes, #representativeAddressTypes, #representedClaimantAddressTypes, #additionalClaimantAddressTypes');
    this.telephoneNumberHeading = this.page.getByRole('heading', { name: /What is your telephone number\? \(optional\)|What is the representative's phone number\? \(optional\)/
    });
    this.telephoneNumberInput = this.page.locator('#telephone-number, #representativePhoneNumber');
    this.communicationPreferenceHeading = this.page.getByRole('heading', { name: 'Communication preference (Optional)' });
    this.formatOfContactRadioGroup = page.locator(
      'fieldset:has(legend:text-matches("(What format would you like to be contacted in\\?|How would you like us to contact you\\?)", "i"))'
    );
    this.languageRadioGroup = page.locator('fieldset:has(legend:text("What language do you want us to use when we contact you?"))');
    this.speakingLanguageRadioGroup = page.locator('fieldset:has(legend:text("If a hearing is required, what language do you want to speak at a hearing?"))');
    this.hearingFormatHeading = this.page.getByRole('heading', { name: 'Hearing format (Optional)' });
    this.hearingFormatQuestion = this.page.locator('fieldset:has(legend:text("Would you be able to take part in hearings by video and phone?"))');
    this.hearingFormatAudioOption = this.page.locator(`#hearingPreferences-2`);
    this.hearingFormatVideoOption = this.page.locator(`#hearingPreferences`);
    this.hearingPanelPreferenceHeading = this.page.getByRole('heading', { name: 'Preference for judge or panel' });
    this.hearingPanelPreferenceNoPreference = this.page.getByLabel('I have no preference');
    this.extraSupportHeading = this.page.getByRole('heading', { name: /extra support during (your case|the case) \(optional\)/i });
    this.reasonableAdjustmentQuestion = this.page.locator(
      'fieldset:has(legend:text-matches("Do you have a physical, mental or learning disability or long term health condition that means you need support during your case\\?|Does anyone in the claimant party have a physical, mental or learning disability or health condition that means they need support during the case\\?", "i"))'
    );
    this.reasonableAdjustmentNo = this.page.locator('#reasonableAdjustments-2');
    this.contactDetailsLink = this.page.locator(`a[href="/representative-details?lng=en"]`);
    this.claimantDetailsLink= this.page.locator(`a[href="/represented-claimant-name?lng=en"]`);
    this.representativeType = this.page.locator('#representativeType');
    this.representativeOrgName = this.page.locator('#representativeOrgName');
    this.representativeName = this.page.locator('#representativeName');
    this.claimantEmailAddressHeading = this.page.getByRole('heading', { name: 'Claimant’s email address'});
    this.titlePersonalDetail = this.page.locator('#additionalClaimantTitle');
    this.firstNamePersonalDetail = this.page.locator('#additionalClaimantFirstName');
    this.lastNamePersonalDetail = this.page.locator('#additionalClaimantLastName');
    this.emailAddress = this.page.locator('#additionalClaimantLastName');
    //Your-support section
    this.continueToYourSupportQuestionButton = this.page.getByRole('button', { name: 'Continue to the questions' });3
    this.iDontNeedSupportButton = this.page.getByRole('button', { name: 'I do not need any support at this time' });
  }

  //click personal details link and enter details
  async clickPersonalDetailsLink() {
    await this.page.waitForLoadState('load');
    await this.personalDetailsLink.click();
  }

  async enterDob() {
    await Promise.all([
      expect(this.dobHeading).toBeVisible(),
       expect(this.dobGroup).toBeVisible()
    ]);
    //enter date of birth
    await this.dobGroup.getByLabel('Day').fill('02');
    await this.dobGroup.getByLabel('Month').fill('01');
    await this.dobGroup.getByLabel('Year').fill('1990');
    await this.saveAndContinueButton();
  }

  async selectSexAndTitle() {
    await this.page.waitForLoadState('load');
    //select sex and enter title
    await expect(this.sexAndPreferredTitleHeading).toBeVisible();
    await this.page.locator(`#sex`).check();

    await this.page.locator('#preferredTitle').fill('Mr');
    await this.saveAndContinueButton();
  }

  async enterPostcode(postcode: string, addressOption: string) {
    await this.page.waitForLoadState('load');
    await expect(this.homeAddressHeading).toBeVisible();
    //Enter postcode for claimant address
    await this.postCodeInput.fill(postcode);
    await this.saveAndContinueButton();

    await expect(this.selectAnAddressHeading).toBeVisible();
    await this.selectAddressDropdown.selectOption(addressOption);
    await this.saveAndContinueButton();

    await expect(this.homeAddressHeading).toBeVisible();
    await this.saveAndContinueButton();
  }

  async enterTelephoneNumber() {
    await this.page.waitForLoadState('load');
    //Enter telephone number
    await expect(this.telephoneNumberHeading).toBeVisible();
    await this.telephoneNumberInput.fill('07898787676');
    await this.saveAndContinueButton();
  }

  private async selectFormatOfContact(option: string) {
    await this.page.waitForLoadState('load');
    await expect(this.formatOfContactRadioGroup).toBeVisible();
    const optionLocator = this.formatOfContactRadioGroup.getByRole('radio', { name: option });
    await expect(optionLocator).toBeVisible();
    await optionLocator.check();
  }

  private async selectLanguageTobeContactedIn(option: string) {
    await this.page.waitForLoadState('load');
    await expect(this.languageRadioGroup).toBeVisible();
    let optionLocator = this.languageRadioGroup.getByRole('radio', { name: option });
    switch (option.toLowerCase()) {
      case 'english':
        optionLocator = this.languageRadioGroup.locator(`#update-preference-language-2`);
        break;
      case 'welsh':
        optionLocator = this.languageRadioGroup.locator(`#update-preference-language`);
        break;
      default:
        throw new Error(
          '... check the provided language option. you have not specified a valid language such as English or Welsh',
        );
    }
    await expect(optionLocator).toBeVisible();
    await optionLocator.click();
  }

  private async selectHearingLanguage(option: string) {
    await this.page.waitForLoadState('load');
    await expect(this.speakingLanguageRadioGroup).toBeVisible();
    const optionLocator = this.speakingLanguageRadioGroup.getByRole('radio', { name: option });
    await expect(optionLocator).toBeVisible();
    await optionLocator.check();
  }

  async selectHowToBeContacted(location: string, format:string = 'Email', contactLanguage: string = 'English', hearingLanguage: string = 'English') {
    //select option for how to be contacted
    //the communication preference combination should be tested in functional-test
    await expect(this.communicationPreferenceHeading).toBeVisible();
    await this.selectFormatOfContact(format);

    switch (location) {
      case 'England':
      case 'Wales':
      case 'England & Wales':
        await Promise.all([
          this.selectLanguageTobeContactedIn(contactLanguage),
          this.selectHearingLanguage(hearingLanguage)
        ]);
        break;
      case 'Scotland':
        // do nothing
        break;
      default:
        throw new Error(
          '... check the provided location. you have not specified a valid location such as England, Wales or Scotland',
        );
    }
    await this.saveAndContinueButton();
  }

  async selectHearingPreference() {
    await this.page.waitForLoadState('load');
    //Select hearing preference option - video hearing
    await Promise.all([
      expect(this.hearingFormatHeading).toBeVisible(),
      expect(this.hearingFormatQuestion).toBeVisible(),
      expect(this.hearingFormatAudioOption).toBeVisible(),
      expect(this.hearingFormatVideoOption).toBeVisible()
    ]);


    await this.hearingFormatVideoOption.click();
    await this.saveAndContinueButton();
    await this.completeHearingPanelPreferenceIfEnabled();
  }

  private async completeHearingPanelPreferenceIfEnabled() {
    await this.page.waitForURL(/\/(hearing-panel-preference|reasonable-adjustments)(?:\?.*)?$/);

    if (new URL(this.page.url()).pathname !== '/hearing-panel-preference') {
      return;
    }

    await expect(this.hearingPanelPreferenceHeading).toBeVisible();
    await this.hearingPanelPreferenceNoPreference.check();
    await this.saveAndContinueButton();
  }

  async processYourSupportNeeds() {
    await this.page.waitForLoadState('load');
    await this.page.waitForURL(/\/your-support(?:\?.*)?$/);
    await expect(this.continueToYourSupportQuestionButton).toBeVisible();
    await expect(this.iDontNeedSupportButton).toBeVisible();

    await this.iDontNeedSupportButton.click();
  }

  async selectReasonableAdjustment() {
    await this.page.waitForURL(/\/reasonable-adjustments(?:\?.*)?$/);
    //Select No to reasonable adjustment question
    await this.page.waitForLoadState('load');
    await Promise.all([
      expect(this.extraSupportHeading).toBeVisible(),
      expect(this.reasonableAdjustmentQuestion).toBeVisible(),
      expect(this.reasonableAdjustmentNo).toBeVisible()

  ]);
    await this.reasonableAdjustmentNo.click();
    await this.saveAndContinueButton();
  }

  /**
   * Process personal details section
   * @param postcode
   * @param location
   * @param addressOption
   */
  async processPersonalDetails(postcode: string, location: string, addressOption: string) {
    await this.page.waitForLoadState('load');
    await this.clickPersonalDetailsLink();
    await this.enterDob();
    await this.selectSexAndTitle();
    await this.enterPostcode(postcode, addressOption);
    await this.enterTelephoneNumber();
    await this.selectHowToBeContacted(location);
    await this.selectHearingPreference();
    if(location === 'Scotland'){
      await this.processYourSupportNeeds();
    }else {
      await this.selectReasonableAdjustment();
    }
    await this.confirmHaveYouCompletedThisSection();
  }

  async processRepresentativeDetails(postcode: string, location: string, addressOption: string) {
    await this.page.waitForLoadState('load');
    await this.clickContactDetailsLink();
    await this.enterRepresentativeDetails();
    await this.organizationName();
    await this.enterRepresentativeName();
    await this.enterPostcode(postcode, addressOption);
    await this.enterTelephoneNumber();
    await this.selectHowToBeContacted(location);
    await this.selectHearingPreference();
    await this.selectReasonableAdjustment();
    await this.confirmHaveYouCompletedThisSection();
  }

  async  clickContactDetailsLink() {
    await this.contactDetailsLink.click();
  }

  async enterRepresentativeDetails() {
    await expect(this.representativeType).toBeVisible();
    await this.representativeType.selectOption('Law centre');
  }

  async organizationName() {
    await expect(this.representativeOrgName).toBeVisible();
    await this.representativeOrgName.fill('Test Organization');
  }

  async enterRepresentativeName(){
    await expect(this.representativeName).toBeVisible();
    await this.representativeName.fill('Test Representative');
    await this.saveAndContinueButton();
  }

  async enterClaimantEmailAddress(){
    await this.page.waitForLoadState('load');
    await expect(this.claimantEmailAddressHeading).toBeVisible();
    await this.page.locator(`#representedClaimantEmail`).fill('et.citizen2UI@testmail.com');
    await this.saveAndContinueButton();
  }

  async processClaimantDetails(postcode: string, addressOption: string) {
    await this.page.waitForLoadState('load');
    await this.claimantDetailsLink.click();
    await expect(this.page.getByRole('heading', { name: 'Claimant\'s name' })).toBeVisible();
    await this.page.locator('#representedClaimantFirstName').fill('Test');
    await this.page.locator('#representedClaimantLastName').fill('Claimant');
    await this.saveAndContinueButton();
    await this.enterDob();
    await this.selectSexAndTitle();
    await this.enterPostcode(postcode, addressOption);
    await this.enterClaimantEmailAddress();
    await this.confirmHaveYouCompletedThisSection();
  }

  async processPersonalDetailsForClaimant(claimantFirstname:string, climantLastname:string) {
    await expect(this.page.getByRole('heading', { name: 'Personal details of another claimant' })).toBeVisible();
    await this.titlePersonalDetail.fill('Mr');
    await this.firstNamePersonalDetail.fill(claimantFirstname);
    await this.lastNamePersonalDetail.fill(climantLastname);
    await this.enterDob();
    await this.saveAndContinueButton();
  }

  async enterClaimantHomeAddress(postcode:string, addressOption:string) {
      await this.page.waitForLoadState('load');
      await expect(this.homeAddressHeading).toBeVisible();
      //Enter postcode for claimant address
      await this.postCodeInput.fill(postcode);
      await this.saveAndContinueButton();

    await this.page.waitForLoadState('load');
      await expect(this.selectAnAddressHeading).toBeVisible();
      await this.selectAddressDropdown.selectOption(addressOption);
      await this.saveAndContinueButton();
  }

  async enterAnotherClaimantDetails(addClaimant:boolean) {
    await expect(this.page.locator('#add-another-claimant-radio')).toBeVisible();
    if (addClaimant) {
      await this.page.locator('#add-another-claimant-radio').check();
    } else {
      await this.page.locator('#add-another-claimant-radio-2').check();
    }
    await this.saveAndContinueButton();
  }

  async groupRepresentative() {
    await expect(this.page.locator('#leadClaimant')).toBeVisible();
    await this.page.locator('#leadClaimant').check();
    await this.saveAndContinueButton();
  }


  async addClaimantsDetailsManually() {
    await this.processPersonalDetailsForClaimant(userDetailsData.claimantsFirstName, userDetailsData.claimantsLastName);
    await this.enterClaimantHomeAddress(userDetailsData.workPostcode, userDetailsData.selectedWorkAddress);
    await this.enterAnotherClaimantDetails(true);
    await this.processPersonalDetailsForClaimant(userDetailsData.secondClaimantsFirstName, userDetailsData.secondClaimantsLastName);
    await this.enterClaimantHomeAddress(userDetailsData.representativePostcode, userDetailsData.representativeAddressOption);
    await this.enterAnotherClaimantDetails(false);
    await this.groupRepresentative();
    await this.confirmHaveYouCompletedThisSection();
  }

}
