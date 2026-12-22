package uk.gov.hmcts.ethos.replacement.docmosis.service.et3coverage;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Static coverage instructions, kept separate from the case text so the gateway can cache the prefix.
 */
@Component
public class Et3ProcessingPrompt {

    public static final String VERSION = "coverage-v1.12.0";
    private static final String RESOURCE = "ai/et3-coverage-system-instruction.txt";

    private final String instructionText;

    public Et3ProcessingPrompt() throws IOException {
        ClassPathResource resource = new ClassPathResource(RESOURCE);
        try (InputStream input = resource.getInputStream()) {
            instructionText = StreamUtils.copyToString(input, StandardCharsets.UTF_8);
        }
    }

    public String systemInstruction() {
        return instructionText;
    }

    /**
     * Case facts only. The system instruction stays unchanged.
     *
     * @param request section 8 and the ET3 text already mapped from the case
     * @return the user message
     */
    public String casePrompt(Et3CoverageRequest request) {
        StringBuilder prompt = new StringBuilder();
        prompt.append("ET3 contest text:\n");
        prompt.append(request.getEt3Text() == null ? "" : request.getEt3Text());
        prompt.append("\n\nET3 statement:\n");
        prompt.append(request.getEt3StatementText() == null ? "" : request.getEt3StatementText());
        prompt.append("\n\nET1 section 8:\n");
        prompt.append(section8Text(request.getEt1Section8()));
        return prompt.toString();
    }

    private static String section8Text(Et3CoverageRequest.Section8 section8) {
        if (section8 == null) {
            return "No section 8 fields were supplied.";
        }
        StringBuilder text = new StringBuilder();
        text.append("Unfair dismissal: ").append(yesNo(section8.isUnfairDismissal())).append('\n');
        text.append("Discrimination: ").append(discriminationText(section8.getDiscrimination())).append('\n');
        text.append("Whistleblowing: ").append(yesNo(section8.isWhistleblowing())).append('\n');
        text.append("Redundancy pay: ").append(yesNo(section8.isRedundancyPay())).append('\n');
        text.append("Money owed: ").append(owedText(section8.getOwed())).append('\n');
        text.append("Other claims: ").append(blankToEmpty(section8.getOtherClaimText())).append('\n');
        text.append("Background: ").append(blankToEmpty(section8.getBackgroundText()));
        return text.toString();
    }

    private static String discriminationText(Et3CoverageRequest.Discrimination discrimination) {
        if (discrimination == null) {
            return "none";
        }
        List<String> grounds = new ArrayList<>();
        addIf(grounds, discrimination.isAge(), "age");
        addIf(grounds, discrimination.isRace(), "race");
        addIf(grounds, discrimination.isGenderReassignment(), "gender reassignment");
        addIf(grounds, discrimination.isDisability(), "disability");
        addIf(grounds, discrimination.isPregnancyOrMaternity(), "pregnancy or maternity");
        addIf(grounds, discrimination.isMarriageOrCivilPartnership(), "marriage or civil partnership");
        addIf(grounds, discrimination.isSexualOrientation(), "sexual orientation");
        addIf(grounds, discrimination.isSex(), "sex");
        addIf(grounds, discrimination.isReligionOrBelief(), "religion or belief");
        return grounds.isEmpty() ? "none" : String.join(", ", grounds);
    }

    private static String owedText(Et3CoverageRequest.Owed owed) {
        if (owed == null) {
            return "none";
        }
        List<String> sums = new ArrayList<>();
        addIf(sums, owed.isNoticePay(), "notice pay");
        addIf(sums, owed.isHolidayPay(), "holiday pay");
        addIf(sums, owed.isArrearsOfPay(), "arrears of pay");
        addIf(sums, owed.isOtherPayments(), "other payments");
        return sums.isEmpty() ? "none" : String.join(", ", sums);
    }

    private static void addIf(List<String> values, boolean included, String label) {
        if (included) {
            values.add(label);
        }
    }

    private static String yesNo(boolean value) {
        return value ? "yes" : "no";
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value;
    }
}
