package com.setupsworks.marunthagam.modules.sales.service;

import java.util.List;
import java.util.UUID;

import com.setupsworks.marunthagam.modules.sales.dto.response.PosBluetoothPrinterResponse;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * MOB-06: how the phone web counter talks to a Bluetooth receipt printer. Printer makers use different GATT services, so
 * the ids are configuration (ADR-0031): add a printer's ids here without releasing the app. {@code chunkBytes} and
 * {@code chunkPause}: how much is written at a time and the wait between writes; {@code columns}: the characters per line
 * of the paper widths offered, narrowest first.
 */
@ConfigurationProperties("meno.sales.bluetooth-printer")
@Schema(name = "PosBluetoothPrinter")
public record BluetoothPrinterProperties(@DefaultValue List<String> services, @DefaultValue List<String> characteristics,
        @DefaultValue("100") int chunkBytes, @DefaultValue("20") int chunkPauseMs, @DefaultValue({ "32", "48" }) List<Integer> columns) {

    public BluetoothPrinterProperties {
        services = services.stream().map(BluetoothPrinterProperties::uuid).toList();
        characteristics = characteristics.stream().map(BluetoothPrinterProperties::uuid).toList();
        if (chunkBytes < 20 || chunkBytes > 512 || chunkPauseMs < 0 || chunkPauseMs > 1000) {
            throw new IllegalArgumentException("meno.sales.bluetooth-printer: chunk-bytes is 20 to 512, chunk-pause-ms 0 to 1000");
        }
        if (columns.isEmpty() || columns.stream().anyMatch(c -> c < 24 || c > 64)) {
            throw new IllegalArgumentException("meno.sales.bluetooth-printer.columns must be 24 to 64");
        }
    }

    PosBluetoothPrinterResponse response() {
        return new PosBluetoothPrinterResponse(services, characteristics, chunkBytes, chunkPauseMs, columns);
    }

    /** A bad id stops the start, not the first print. */
    private static String uuid(String value) {
        return UUID.fromString(value.trim()).toString();
    }
}
