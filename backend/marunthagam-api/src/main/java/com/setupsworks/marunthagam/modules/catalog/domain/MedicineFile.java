package com.setupsworks.marunthagam.modules.catalog.domain;

import java.io.Closeable;
import java.io.IOException;
import java.util.List;

/** The Medicine export while it is written: the header is written when it is made, then a row per medicine. */
public interface MedicineFile extends Closeable {

    /** One medicine; a null cell is an empty cell. */
    void row(List<String> cells) throws IOException;

    /** After the last row, and only when every row was written: a failed export never ends as a whole-looking workbook. */
    void finish() throws IOException;
}
