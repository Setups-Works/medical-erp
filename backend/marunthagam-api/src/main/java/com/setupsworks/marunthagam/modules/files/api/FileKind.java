package com.setupsworks.marunthagam.modules.files.api;

/**
 * The kinds of file the store can recognise from their bytes. Add a value (and its check in
 * {@code FileSniffer}) when a module needs another kind, for example PDF for prescriptions.
 */
public enum FileKind {
    CSV("text/csv"),
    XLSX("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    PDF("application/pdf"),
    JPEG("image/jpeg"),
    PNG("image/png");

    private final String contentType;

    FileKind(String contentType) {
        this.contentType = contentType;
    }

    public String contentType() {
        return contentType;
    }

    /** The kind whose content type this is (what the store saved), or null. */
    public static FileKind ofContentType(String contentType) {
        for (FileKind k : values()) {
            if (k.contentType.equals(contentType)) {
                return k;
            }
        }
        return null;
    }
}
