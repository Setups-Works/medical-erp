package com.setupsworks.marunthagam.modules.assistant.service;

import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.integer;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.number;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.schema;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.string;
import static com.setupsworks.marunthagam.modules.assistant.service.ToolArguments.text;
import static com.setupsworks.marunthagam.modules.assistant.service.SalesTools.money;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import com.setupsworks.marunthagam.common.gst.GstCalculator;
import com.setupsworks.marunthagam.modules.catalog.api.BillingItems;
import com.setupsworks.marunthagam.modules.catalog.api.TaxRateDirectory;
import com.setupsworks.marunthagam.modules.inventory.api.ReorderFacts;
import com.setupsworks.marunthagam.modules.inventory.api.SaleStock;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** AIA-06 / AIA-07: stock figures and a price quote (never a bill) from the inventory, catalog and tax services. */
@Configuration(proxyBeanMethods = false)
class StockTools {

    private static final int CATALOGUE_LIMIT = 5000;

    private static UUID oneBranch(UUID branchId) {
        if (branchId == null) {
            throw new AssistantTool.BadArgument("ask the person to choose one branch: stock is kept per branch");
        }
        return branchId;
    }

    private static Map<UUID, BillingItems.Item> byId(List<BillingItems.Item> items) {
        return items.stream().collect(Collectors.toMap(BillingItems.Item::id, i -> i, (a, b) -> a));
    }

    private static String qty(BigDecimal v) {
        return v == null ? "" : v.stripTrailingZeros().toPlainString();
    }

    @Bean
    AssistantTool lowStockTool(ReorderFacts facts, BillingItems items, Clock clock) {
        return new AssistantTool() {
            public String name() {
                return "get_low_stock_items";
            }

            public String description() {
                return "Items at or below their reorder level in the branch.";
            }

            public String permission() {
                return "inventory.stock.view";
            }

            public Map<String, Object> parameters() {
                return schema(Map.of("limit", number("1 to 50")), List.of());
            }

            public Card run(UUID tenantId, UUID branchId, Map<String, Object> a) {
                int limit = integer(a, "limit", 20, 1, 50);
                var levels = facts.stockAndLevels(tenantId, oneBranch(branchId), ToolArguments.today(clock));
                var low = levels.entrySet().stream().filter(e -> e.getValue().minQty() != null && e.getValue().onHand().compareTo(e.getValue().minQty()) <= 0)
                        .sorted(Comparator.comparing((Map.Entry<UUID, ReorderFacts.ItemStock> e) -> e.getValue().onHand())).limit(limit).toList();
                var names = byId(items.find(tenantId, low.stream().map(Map.Entry::getKey).toList()));
                return new Card(name(), "Low stock", List.of("Item", "On hand", "Reorder level"), low.stream()
                        .map(e -> List.of(names.containsKey(e.getKey()) ? names.get(e.getKey()).name() : "Unknown item", qty(e.getValue().onHand()), qty(e.getValue().minQty()))).toList());
            }
        };
    }

    @Bean
    AssistantTool expiringTool(SaleStock stock, BillingItems items, Clock clock) {
        return new AssistantTool() {
            public String name() {
                return "get_expiring_batches";
            }

            public String description() {
                return "Batches that expire within a number of days, with quantity and value at cost.";
            }

            public String permission() {
                return "inventory.stock.view";
            }

            public Map<String, Object> parameters() {
                return schema(Map.of("withinDays", number("1 to 365"), "limit", number("1 to 50")), List.of());
            }

            public Card run(UUID tenantId, UUID branchId, Map<String, Object> a) {
                int days = integer(a, "withinDays", 60, 1, 365);
                int limit = integer(a, "limit", 20, 1, 50);
                LocalDate today = ToolArguments.today(clock);
                var all = byId(items.all(tenantId, CATALOGUE_LIMIT));
                var batches = stock.sellable(tenantId, oneBranch(branchId), all.keySet(), today.minusDays(1)).stream()
                        .filter(b -> b.expiryDate() != null && !b.expiryDate().isAfter(today.plusDays(days)) && b.onHandQty().signum() > 0)
                        .sorted(Comparator.comparing(SaleStock.Batch::expiryDate)).toList();
                BigDecimal value = batches.stream().map(b -> b.unitCost() == null ? BigDecimal.ZERO : b.unitCost().multiply(b.onHandQty())).reduce(BigDecimal.ZERO, BigDecimal::add);
                var rows = new ArrayList<List<String>>(batches.stream().limit(limit).map(b -> List.of(all.get(b.itemId()).name(), b.batchNo(), b.expiryDate().toString(), qty(b.onHandQty()),
                        b.unitCost() == null ? "" : money(b.unitCost().multiply(b.onHandQty())))).toList());
                rows.add(List.of("Total (" + batches.size() + " batches)", "", "", "", money(value)));
                return new Card(name(), "Expiring in " + days + " days", List.of("Item", "Batch", "Expiry", "Quantity", "Value at cost"), rows);
            }
        };
    }

    @Bean
    AssistantTool searchStockTool(SaleStock stock, BillingItems items, Clock clock) {
        return new AssistantTool() {
            public String name() {
                return "search_inventory";
            }

            public String description() {
                return "Find items by name, salt or barcode with their batches, stock and MRP. Returns item ids for quote_bill.";
            }

            public String permission() {
                return "inventory.stock.view";
            }

            public Map<String, Object> parameters() {
                return schema(Map.of("query", string("2 to 60 characters"), "limit", number("1 to 20")), List.of("query"));
            }

            public Card run(UUID tenantId, UUID branchId, Map<String, Object> a) {
                String query = text(a, "query", 2, 60);
                int limit = integer(a, "limit", 10, 1, 20);
                var found = items.search(tenantId, query, limit);
                var batches = stock.sellable(tenantId, oneBranch(branchId), found.stream().map(BillingItems.Item::id).toList(), ToolArguments.today(clock).minusDays(1));
                var rows = new ArrayList<List<String>>();
                for (var i : found) {
                    var mine = batches.stream().filter(b -> b.itemId().equals(i.id()) && b.onHandQty().signum() > 0).toList();
                    if (mine.isEmpty()) {
                        rows.add(List.of(i.name(), i.id().toString(), "", "", "0", ""));
                    }
                    mine.forEach(b -> rows.add(List.of(i.name(), i.id().toString(), b.batchNo(), String.valueOf(b.expiryDate()), qty(b.onHandQty()), money(b.mrp()))));
                }
                return new Card(name(), "Stock for “" + query + "”", List.of("Item", "Item id", "Batch", "Expiry", "On hand", "MRP"), rows.stream().limit(40).toList());
            }
        };
    }

    @Bean
    AssistantTool quoteTool(SaleStock stock, BillingItems items, TaxRateDirectory taxes, Clock clock) {
        return new AssistantTool() {
            public String name() {
                return "quote_bill";
            }

            public String description() {
                return "Price a few items at MRP with GST as a quote (not an invoice). Use item ids from search_inventory.";
            }

            public String permission() {
                return "sales.invoice.create";
            }

            public Map<String, Object> parameters() {
                return schema(Map.of("lines", Map.of("type", "array", "minItems", 1, "maxItems", 20, "items",
                        schema(Map.of("itemId", string("item id"), "qty", number("1 to 1000 packs")), List.of("itemId", "qty")))), List.of("lines"));
            }

            public Card run(UUID tenantId, UUID branchId, Map<String, Object> a) {
                if (!(a.get("lines") instanceof List<?> lines) || lines.isEmpty() || lines.size() > 20) {
                    throw new BadArgument("lines must list 1 to 20 items");
                }
                UUID branch = oneBranch(branchId);
                LocalDate today = ToolArguments.today(clock);
                var rows = new ArrayList<List<String>>();
                BigDecimal taxable = BigDecimal.ZERO, gst = BigDecimal.ZERO, total = BigDecimal.ZERO;
                for (Object o : lines) {
                    if (!(o instanceof Map<?, ?> raw)) {
                        throw new BadArgument("each line needs itemId and qty");
                    }
                    @SuppressWarnings("unchecked")
                    Map<String, Object> line = (Map<String, Object>) raw;
                    UUID id;
                    try {
                        id = UUID.fromString(String.valueOf(line.get("itemId")));
                    } catch (IllegalArgumentException e) {
                        throw new BadArgument("itemId must come from search_inventory");
                    }
                    int count = integer(line, "qty", 0, 1, 1000);
                    var item = items.find(tenantId, List.of(id)).stream().findFirst().orElseThrow(() -> new BadArgument("unknown item"));
                    var batch = stock.sellable(tenantId, branch, List.of(id), today.minusDays(1)).stream().filter(b -> b.onHandQty().signum() > 0)
                            .min(Comparator.comparing(SaleStock.Batch::expiryDate)).orElse(null);
                    if (batch == null) {
                        rows.add(List.of(item.name(), String.valueOf(count), "", "", "Out of stock"));
                        continue;
                    }
                    var rate = taxes.forHsn(item.hsnCode(), today).orElseThrow(() -> new BadArgument("no GST rate is set for " + item.name()));
                    var priced = GstCalculator.line(new GstCalculator.LineInput(batch.mrp(), BigDecimal.valueOf(count), BigDecimal.ZERO, null, rate.rate()),
                            GstCalculator.PriceMode.MRP_INCLUSIVE, true, GstCalculator.SplitRounding.CGST_FIRST);
                    taxable = taxable.add(priced.taxable());
                    gst = gst.add(priced.gst());
                    total = total.add(priced.total());
                    rows.add(List.of(item.name(), String.valueOf(count), money(batch.mrp()), money(priced.gst()), money(priced.total())));
                }
                rows.add(List.of("Quote total", "", "", money(gst), money(total.setScale(0, RoundingMode.HALF_UP))));
                return new Card(name(), "Quote (not a bill)", List.of("Item", "Packs", "MRP", "GST inside", "Amount"), rows);
            }
        };
    }
}
