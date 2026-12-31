package com.setupsworks.marunthagam.modules.sales.dto.response;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** The printer ids and paper widths of the phone counter (MOB-06). */
@Schema(name = "PosBluetoothPrinter")
public record PosBluetoothPrinterResponse(List<String> services, List<String> characteristics, int chunkBytes, int chunkPauseMs, List<Integer> columns) {
}
