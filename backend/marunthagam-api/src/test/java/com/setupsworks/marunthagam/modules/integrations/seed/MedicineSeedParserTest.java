package com.setupsworks.marunthagam.modules.integrations.seed;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;

import org.junit.jupiter.api.Test;

/** The seed CSV reader (CAT-10): our header, the common alternative spellings, skipped rows and stable ids. */
class MedicineSeedParserTest {

    @Test
    void readsOurHeaderAndSkipsBadRows() throws IOException {
        var result = MedicineSeedParser.parse(new StringReader("""
                name,composition,dosage_form,manufacturer,pack_type,pack_quantity,packaging,mrp
                Samplecillin 500 Capsule,Samplecillin (500mg),Capsule,Example Labs,Strip,10,strip of 10,85.50
                ,No name,Tablet,X,Strip,10,strip,1
                Negative,Neg (1mg),Tablet,X,Strip,10,strip,-1
                Zero Pack,Zero (1mg),Tablet,X,Strip,0,strip,1
                """));

        assertThat(result.skipped()).isEqualTo(3);
        assertThat(result.rows()).hasSize(1);
        var r = result.rows().get(0);
        assertThat(r.id()).matches("^SEED[A-F0-9]{12}$");
        assertThat(r.mrp()).isEqualByComparingTo(new BigDecimal("85.50"));
        assertThat(r.packQuantity()).isEqualByComparingTo(BigDecimal.TEN);
        assertThat(r.manufacturer()).isEqualTo("Example Labs");
    }

    @Test
    void acceptsCommonAlternativeSpellingsAndDropsDiscontinued() throws IOException {
        var result = MedicineSeedParser.parse(new StringReader("""
                name,price,manufacturer_name,type,pack_size_label,short_composition1,short_composition2,Is_discontinued
                Alpha 10 Tablet,"1,250.00",Alpha Co,allopathy,strip of 10 tablets,Alphamycin (10mg),Betamycin (5mg),False
                Old Tablet,5,Old Co,allopathy,strip of 10,Oldmycin (1mg),,True
                """));

        assertThat(result.rows()).hasSize(1);
        var r = result.rows().get(0);
        assertThat(r.composition()).isEqualTo("Alphamycin (10mg) + Betamycin (5mg)");
        assertThat(r.mrp()).isEqualByComparingTo(new BigDecimal("1250.00"));
        assertThat(r.packaging()).isEqualTo("strip of 10 tablets");
        assertThat(r.manufacturer()).isEqualTo("Alpha Co");
    }

    @Test
    void sameMedicineGivesTheSameIdAndIsLoadedOnce() throws IOException {
        var result = MedicineSeedParser.parse(new StringReader("""
                name,manufacturer,packaging
                Dup Tablet,Dup Co,strip of 10
                DUP TABLET,dup co,Strip of 10
                Dup Tablet,Dup Co,strip of 15
                """));

        assertThat(result.rows()).hasSize(2);
        assertThat(MedicineSeedParser.id("Dup Tablet", "Dup Co", "strip of 10")).isEqualTo(MedicineSeedParser.id("DUP TABLET", "dup co", "STRIP OF 10"));
    }

    @Test
    void anEmptyFileHasNoRows() throws IOException {
        var result = MedicineSeedParser.parse(new StringReader("name,mrp\n"));

        assertThat(result.rows()).isEmpty();
        assertThat(result.skipped()).isZero();
    }
}
