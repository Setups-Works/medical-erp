package com.setupsworks.marunthagam.modules.catalog.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.setupsworks.marunthagam.common.error.MarunthagamException;

import jakarta.validation.Validation;
import jakarta.validation.Validator;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** What a bulk update may write: the allow-list and the Edit medicine form's value rules, no database. */
class BulkItemChangesTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void allowListHoldsNoRegulatoryField() {
        assertThat(BulkItemField.values()).extracting(BulkItemField::key)
                .containsExactly("hsnCode", "brand", "dosageForm", "category", "maxDiscountPct");
        assertThat(BulkItemField.values()).extracting(BulkItemField::column)
                .containsExactly("hsn_code", "brand", "dosage_form", "category_id", "max_discount_pct");
        for (String regulatory : List.of("name", "code", "schedule", "rxRequired", "manufacturerName", "active")) {
            assertThat(BulkItemField.byKey(regulatory)).as(regulatory).isEmpty();
        }
    }

    @Test
    void trimsValuesAndBlankOrNullClearsTheField() {
        Map<String, String> raw = new LinkedHashMap<>();
        raw.put("dosageForm", "  Syrup ");
        raw.put("hsnCode", " ");
        raw.put("brand", null);
        Map<BulkItemField, String> changes = BulkItemChanges.parse(raw, validator);
        assertThat(changes).containsEntry(BulkItemField.DOSAGE_FORM, "Syrup")
                .containsEntry(BulkItemField.HSN_CODE, null).containsEntry(BulkItemField.BRAND, null);
        // In the list's order, whatever order the request had.
        assertThat(changes.keySet()).containsExactly(BulkItemField.HSN_CODE, BulkItemField.BRAND,
                BulkItemField.DOSAGE_FORM);
        assertThat(BulkItemChanges.byKey(changes)).containsEntry("dosageForm", "Syrup");
    }

    @Test
    void anFieldOutsideTheAllowListIsRefused() {
        for (String key : List.of("schedule", "rxRequired", "manufacturerName", "name", "code", "unknown")) {
            assertThatThrownBy(() -> BulkItemChanges.parse(Map.of(key, "x"), validator))
                    .isInstanceOfSatisfying(MarunthagamException.class, e -> {
                        assertThat(e.code()).isEqualTo("BULK_FIELD_NOT_ALLOWED");
                        assertThat(e.status()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
                    });
        }
    }

    @Test
    void anEmptySetOfChangesIsRefused() {
        assertThatThrownBy(() -> BulkItemChanges.parse(Map.of(), validator)).isInstanceOfSatisfying(MarunthagamException.class,
                e -> assertThat(e.status()).isEqualTo(HttpStatus.BAD_REQUEST));
        assertThatThrownBy(() -> BulkItemChanges.parse(null, validator)).isInstanceOf(MarunthagamException.class);
    }

    @Test
    void valuesFollowTheEditFormsRules() {
        for (String ok : List.of("3004", "300490", "30049099")) {
            assertThat(BulkItemChanges.parse(Map.of("hsnCode", ok), validator)).containsEntry(BulkItemField.HSN_CODE, ok);
        }
        for (String bad : List.of("123", "12345", "3004909", "30A4", "123456789")) {
            assertThatThrownBy(() -> BulkItemChanges.parse(Map.of("hsnCode", bad), validator))
                    .as(bad).isInstanceOfSatisfying(MarunthagamException.class, e -> {
                        assertThat(e.code()).isEqualTo("COMMON_VALIDATION_FAILED");
                        assertThat(e.properties().get("errors").toString()).contains("changes.hsnCode")
                                .contains(ItemFieldRules.HSN_MESSAGE);
                    });
        }
        assertThatThrownBy(() -> BulkItemChanges.parse(Map.of("brand", "x".repeat(ItemFieldRules.BRAND_MAX + 1)),
                validator)).isInstanceOf(MarunthagamException.class);
        assertThat(BulkItemChanges.parse(Map.of("brand", "x".repeat(ItemFieldRules.BRAND_MAX)), validator)).hasSize(1);
        assertThatThrownBy(() -> BulkItemChanges.parse(Map.of("dosageForm", "Tab\u0007let"), validator))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> BulkItemChanges.parse(Map.of("dosageForm", "y".repeat(61)), validator))
                .isInstanceOf(MarunthagamException.class);
    }

    @Test
    void valuesAreCheckedAsTypedBeforeTrimming() {
        // A control character at the end would be trimmed away; the Edit form refuses it, so bulk does too.
        assertThatThrownBy(() -> BulkItemChanges.parse(Map.of("dosageForm", "Tablet\u0007"), validator))
                .isInstanceOf(MarunthagamException.class);
        assertThatThrownBy(() -> BulkItemChanges.parse(Map.of("brand", "\t"), validator))
                .isInstanceOf(MarunthagamException.class);
        // Plain spaces around a value are fine and trimmed.
        assertThat(BulkItemChanges.parse(Map.of("hsnCode", " 3004 "), validator)).containsEntry(BulkItemField.HSN_CODE, "3004");
    }

    @Test
    void everyBadFieldIsReportedAtOnce() {
        assertThatThrownBy(() -> BulkItemChanges.parse(Map.of("hsnCode", "12", "brand", "x".repeat(121)), validator))
                .isInstanceOfSatisfying(MarunthagamException.class, e -> assertThat((List<?>) e.properties().get("errors"))
                        .hasSize(2));
    }
}
