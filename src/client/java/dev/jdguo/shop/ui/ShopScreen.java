package dev.jdguo.shop.ui;

import com.google.gson.JsonObject;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ConfirmScreen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ArmorItem;
import net.minecraft.item.BlockItem;
import net.minecraft.item.BowItem;
import net.minecraft.item.CrossbowItem;
import net.minecraft.item.FishingRodItem;
import net.minecraft.item.FlintAndSteelItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.MiningToolItem;
import net.minecraft.item.ShearsItem;
import net.minecraft.item.ShieldItem;
import net.minecraft.item.SwordItem;
import net.minecraft.item.TridentItem;
import net.minecraft.registry.Registries;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Optional shop screen. The currency drawer never offers copper or diamonds.
 * The catalog scrolls inside a frame.
 */
public final class ShopScreen extends Screen {
    private static final int CELL = ShopLayout.CARD_HEIGHT;

    private final JsonObject data;
    private final Map<String, String> quantities = new HashMap<>();
    private final List<QuantityBox> quantityFields = new ArrayList<>();
    private ShopDrawer drawer;
    private boolean currencyOpen;
    private String currencyId = ShopQuotes.NOTE;
    private String category = "";
    private int scroll;
    private int frameX;
    private int frameY;
    private int frameW;
    private int frameH;
    private String notice = "";
    private String search = "";
    private TextFieldWidget searchField;

    public ShopScreen(JsonObject data) {
        super(Text.literal("商店"));
        this.data = data == null ? new JsonObject() : data;
        this.currencyId = ShopViewState.fromSnapshot(this.data).currencyId();
    }

    static ShopScreen restore(JsonObject data, ShopViewState state) {
        var screen=new ShopScreen(data, state.currencyId(), state.currencyOpen(), state.category(), state.scroll(), state.quantities());
        screen.search=state.search();
        return screen;
    }

    ShopViewState viewState() {
        captureQuantities();
        return new ShopViewState(currencyId, currencyOpen, category, scroll, quantities,search);
    }

    void show(JsonObject next) {
        client.setScreen(restore(next, viewState()));
    }

    ShopScreen(JsonObject data, String currencyId, boolean currencyOpen, String category, int scroll, Map<String, String> quantities) {
        super(Text.literal("商店"));
        this.data = data == null ? new JsonObject() : data;
        this.currencyId = currencyId == null ? ShopQuotes.NOTE : currencyId;
        this.currencyOpen = currencyOpen;
        this.category = category == null ? "" : category;
        this.scroll = Math.max(0, scroll);
        this.quantities.putAll(quantities);
    }

    @Override
    protected void init() {
        quantityFields.clear();
        List<ShopQuotes.Pay> pays = ShopQuotes.payCurrencies(data);
        if (pays.stream().noneMatch(pay -> pay.id().equals(currencyId))) {
            currencyId = ShopQuotes.NOTE;
        }
        int drawerWidth = ShopLayout.currencyWidth(this.width);
        int drawerHeight = ShopLayout.currencyHeight(currencyOpen, pays.size());
        drawer = new ShopDrawer(client, 8, 8, drawerWidth, drawerHeight);
        drawer.setExpanded(currencyOpen);
        drawer.setChoices(pays.stream().map(pay -> new ShopDrawer.Choice(pay.id(), pay.label())).toList(), currencyId);
        addSelectableChild(drawer);

        addDrawableChild(ButtonWidget.builder(Text.literal("关闭"), button -> close())
                .dimensions(this.width - 68, this.height - 28, 60, 18).build());

        List<String> tabs = tabs();
        if (tabs.stream().noneMatch(tab -> tab.equals(category))) {
            category = tabs.isEmpty() ? "" : tabs.get(0);
        }
        int perRow = Math.max(1, ShopLayout.frameW(this.width) / 88);
        int maxRows = ShopLayout.categoryRows(height);
        int perPage = perRow * maxRows;
        int categoryPage = Math.max(0, tabs.indexOf(category)) / perPage;
        int categoryPages = Math.max(1, (tabs.size() + perPage - 1) / perPage);
        int firstTab = categoryPage * perPage;
        List<String> pageTabs = tabs.subList(Math.min(firstTab, tabs.size()), Math.min(firstTab + perPage, tabs.size()));
        int tabRows = Math.max(1, (pageTabs.size() + perRow - 1) / perRow);
        frameX = ShopLayout.frameX(this.width);
        frameY = ShopLayout.catalogTop(tabRows);
        frameW = ShopLayout.frameW(this.width);
        frameH = ShopLayout.catalogHeight(height,tabRows);
        searchField = new TextFieldWidget(textRenderer,frameX,frameY-22,frameW-50,18,Text.literal("商品搜索"));
        searchField.setMaxLength(64);
        searchField.setText(search);
        addDrawableChild(searchField);
        addDrawableChild(ButtonWidget.builder(Text.literal("搜索"),b->applySearch()).dimensions(frameX+frameW-46,frameY-22,46,18).build());
        addDrawableChild(ButtonWidget.builder(Text.literal("‹"), b -> chooseTab(tabs.get(Math.max(0, categoryPage - 1) * perPage)))
                .dimensions(frameX, 8, 22, 18).build()).active = categoryPage > 0;
        addDrawableChild(ButtonWidget.builder(Text.literal("分类 " + (categoryPage + 1) + "/" + categoryPages), b -> {})
                .dimensions(frameX + 26, 8, Math.max(28, frameW - 52), 18).build()).active = false;
        addDrawableChild(ButtonWidget.builder(Text.literal("›"), b -> chooseTab(tabs.get(Math.min(categoryPages - 1, categoryPage + 1) * perPage)))
                .dimensions(frameX + frameW - 22, 8, 22, 18).build()).active = categoryPage + 1 < categoryPages;
        int tabX = frameX;
        int tabY = 30;
        int shown = 0;
        for (String tab : pageTabs) {
            if (shown > 0 && shown % perRow == 0) { tabX = frameX; tabY += 22; }
            String name = tab;
            int width = Math.min(84, frameW);
            addDrawableChild(ButtonWidget.builder(Text.literal(textRenderer.trimToWidth((name.equals(category) ? "▶ " : "") + name, width - 8)), button -> chooseTab(name))
                    .tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal(name)))
                    .dimensions(tabX, tabY, width, 18).build());
            tabX += width + 4;
            shown++;
        }
        List<ShopQuotes.Item> items = visibleItems();
        int columns = ShopQuotes.columns(frameW);
        int content = ((items.size() + columns - 1) / columns) * CELL + 8;
        scroll = Math.min(scroll, Math.max(0, content - frameH));
        int cellW = Math.max(40, (frameW - 8) / columns);
        for (int index = 0; index < items.size(); index++) {
            int col = index % columns;
            int row = index / columns;
            int cellX = frameX + 4 + col * cellW;
            int cellY = frameY + 4 + row * CELL - scroll;
            if (cellY < frameY || cellY + 88 > frameY + frameH || cellX + 122 > frameX + frameW - 4) {
                continue;
            }
            ShopQuotes.Item item = items.get(index);
            String current = quantities.getOrDefault(item.id(), "1");
            TextFieldWidget field = new TextFieldWidget(textRenderer, cellX, cellY + 48, 42, 16, Text.literal("数量"));
            field.setMaxLength(8);
            field.setText(current == null || current.isBlank() ? "1" : current);
            addDrawableChild(field);
            quantityFields.add(new QuantityBox(item.id(), field));
            String itemId = item.id();
            if (!ShopQuotes.systemTradeEnabled(data, itemId)) {
                addDrawableChild(ButtonWidget.builder(Text.literal("仅市场挂牌"), button -> {})
                        .tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal("该商品系统买卖已关闭，仍可在玩家市场挂牌")))
                        .dimensions(cellX + 46, cellY + 48, 76, 18).build()).active = false;
                continue;
            }
            for(int i=0;i<4;i++){
                int n=i;
                String label=switch(i){case 0->"1";case 1->"16";case 2->"64";default->"全部";};
                var button=addDrawableChild(ButtonWidget.builder(Text.literal(label),b->{
                    int count=switch(n){case 0->1;case 1->16;case 2->64;default->available(itemId);};
                    if(count>0) field.setText(Integer.toString(count));
                }).tooltip(Tooltip.of(Text.literal(n==3?"填入店内当前可见库存，不会立即交易；卖出时仍需核对背包":"仅设置数量，不提交交易")))
                    .dimensions(cellX+i*30,cellY+69,29,17).build());
                if(i==3) button.active=available(itemId)>0;
            }
            addDrawableChild(ButtonWidget.builder(Text.literal("买入"), button -> trade(true, itemId, field))
                    .dimensions(cellX + 46, cellY + 48, 36, 18).build());
            addDrawableChild(ButtonWidget.builder(Text.literal("卖出"), button -> trade(false, itemId, field))
                    .tooltip(net.minecraft.client.gui.tooltip.Tooltip.of(Text.literal("出售以所选货币收款；实际清算资产不足时拒绝")))
                    .dimensions(cellX + 86, cellY + 48, 36, 18).build());
        }
    }

    private void trade(boolean buy, String itemId, TextFieldWidget field) {
        String quantity = field.getText() == null ? "" : field.getText().trim();
        quantities.put(itemId, quantity);
        if (quantity.isEmpty() || !quantity.chars().allMatch(Character::isDigit) || "0".equals(quantity)) {
            notice = "请填写购买或出售的数量。";
            return;
        }
        notice = "";
        int count;
        try {
            count = Integer.parseInt(quantity);
        } catch (NumberFormatException exception) {
            notice = "请填写购买或出售的数量。";
            return;
        }
        if(!buy && currencyId.startsWith("personal:")
                && !"true".equals(ShopQuotes.text(data,"issuerPayoutPreview"))) {
            notice="服务器未提供个人币收款确认，请升级服务端；本次未执行。";
            return;
        }
        boolean explicitCurrency = "true".equals(ShopQuotes.text(data, "explicitCurrency"));
        if (!explicitCurrency && !ShopQuotes.serverCurrency(data, currencyId)) {
            notice = "服务器需要升级商店模组，才能使用所选币种。";
            return;
        }
        String currency = explicitCurrency ? currencyId : null;
        Runnable send=()->{
            notice="已提交 "+count+" 件，正在等待服务器回执。";
            ShopUiClient.sendTrade(buy,itemId,count,currency);
        };
        if(count>=64 || !buy && currencyId.startsWith("personal:")){
            captureQuantities();
            client.setScreen(new ConfirmScreen(yes->{
                client.setScreen(this);
                if(yes) send.run();
            },Text.literal(buy?"核对大额买入":"核对出售数量"),
                Text.literal((buy?"买入 ":"出售 ")+count+" 件 "+itemId+"。实际价格由服务器结算，尚未提交。")));
        }else send.run();
    }

    private int available(String id) {
        try {
            var count=ShopQuotes.stock(data,id);
            var limit=ShopQuotes.text(data,"maxCount");
            return count==null || limit==null ? 0 : Math.max(0,Math.min(Integer.parseInt(count.split(" ",2)[0]),Integer.parseInt(limit)));
        }catch(NumberFormatException ex){return 0;}
    }

    private void applySearch(){
        captureQuantities();
        search=searchField.getText().strip();
        scroll=0;
        clearAndInit();
        setFocused(searchField);
    }

    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(searchField!=null && searchField.isFocused() && (key==257 || key==335)){
            applySearch(); return true;
        }
        return super.keyPressed(key,scan,modifiers);
    }

    @Override
    public void render(DrawContext context, int mouseX, int mouseY, float delta) {
        renderBackground(context);
        context.drawText(textRenderer, "商店 · 单笔上限 " + (ShopQuotes.text(data,"maxCount") == null ? "以服务器为准" : ShopQuotes.text(data,"maxCount")), 8, this.height - 42, 0xFFD0B060, false);
        drawCatalog(context);
        super.render(context, mouseX, mouseY, delta);
        if (drawer != null) {
            drawer.render(context, mouseX, mouseY, delta);
        }
        frame(context, frameX, frameY, frameX + frameW, frameY + frameH);
        if (mouseX >= frameX && mouseX < frameX + frameW && mouseY >= frameY && mouseY < frameY + frameH) {
            int rowOffset = (mouseY - frameY - 4 + scroll) % CELL;
            if (rowOffset >= 20 && rowOffset < 44) {
                context.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(
                        Text.literal("仅参考：静态估算为当前参考价乘数量，未计买卖差价和逐件价格变化。实际成交由服务器逐件计价；个人币收款确认页显示实际报价。"),
                        Math.max(120, Math.min(300, width - 32))), mouseX, mouseY);
            }
        }
        String message = notice.isBlank() ? ShopQuotes.text(data, "message") : notice;
        if (message != null && !message.isBlank()) {
            context.drawText(textRenderer, textRenderer.trimToWidth(message, this.width - 84), 8, this.height - 28, 0xFFFFCC88, false);
            if (mouseY >= this.height - 32 && mouseX < this.width - 76)
                context.drawOrderedTooltip(textRenderer, textRenderer.wrapLines(Text.literal(message), Math.max(120, this.width - 32)), mouseX, mouseY);
        }
    }

    private void chooseTab(String name) {
        captureQuantities();
        category = name;
        scroll = 0;
        client.execute(this::clearAndInit);
    }

    private List<String> tabs() {
        return ShopQuotes.categories(tagged(ShopQuotes.items(data)));
    }

    private List<ShopQuotes.Item> visibleItems() {
        List<ShopQuotes.Item> tagged = tagged(ShopQuotes.items(data));
        var filtered=category==null || category.isBlank()?tagged:ShopQuotes.inCategory(tagged,category);
        if(search.isBlank()) return filtered;
        String term=search.toLowerCase(java.util.Locale.ROOT);
        return tagged.stream().filter(i->(i.name()+" "+i.id()).toLowerCase(java.util.Locale.ROOT).contains(term)).toList();
    }

    private List<ShopQuotes.Item> tagged(List<ShopQuotes.Item> items) {
        List<ShopQuotes.Item> rows = new ArrayList<>();
        for (ShopQuotes.Item item : items) {
            rows.add(new ShopQuotes.Item(item.id(), item.name(), item.diamondPrice(), item.notes(), categoryOf(item)));
        }
        return rows;
    }

    private String categoryOf(ShopQuotes.Item item) {
        if (item.category() != null && !item.category().isBlank()) {
            return item.category();
        }
        ItemStack stack = icon(item.id());
        if (stack.isEmpty()) {
            return "其他";
        }
        var vanilla = stack.getItem();
        if (vanilla.getFoodComponent() != null) {
            return "食物与饮品";
        }
        if (vanilla instanceof SwordItem || vanilla instanceof BowItem || vanilla instanceof CrossbowItem
                || vanilla instanceof ArmorItem || vanilla instanceof TridentItem || vanilla instanceof ShieldItem) {
            return "战斗";
        }
        if (vanilla instanceof MiningToolItem || vanilla instanceof FishingRodItem || vanilla instanceof ShearsItem
                || vanilla instanceof FlintAndSteelItem) {
            return "工具与实用物品";
        }
        String path = Registries.ITEM.getId(vanilla).getPath();
        if (path.contains("redstone") || path.contains("piston") || path.contains("observer")
                || path.contains("repeater") || path.contains("comparator") || path.contains("hopper")
                || path.contains("dispenser") || path.contains("dropper") || path.contains("lever")
                || path.contains("button") || path.contains("pressure_plate") || path.contains("rail")) {
            return "红石";
        }
        if (vanilla instanceof BlockItem) {
            if (path.contains("wool") || path.contains("terracotta") || path.contains("concrete")
                    || path.contains("carpet") || path.contains("stained") || path.contains("glass")) {
                return "染色方块";
            }
            if (path.contains("log") || path.contains("wood") || path.contains("leaves") || path.contains("ore")
                    || path.contains("dirt") || path.contains("sand") || path.contains("gravel")
                    || path.contains("stone") && !path.contains("redstone")) {
                return "自然方块";
            }
            if (path.contains("chest") || path.contains("furnace") || path.contains("crafting")
                    || path.contains("bed") || path.contains("barrel") || path.contains("table")) {
                return "功能方块";
            }
            return "建筑方块";
        }
        return "原材料";
    }

    private void drawCatalog(DrawContext context) {
        List<ShopQuotes.Item> items = visibleItems();
        int columns = ShopQuotes.columns(frameW);
        int cellW = Math.max(40, (frameW - 8) / columns);
        context.enableScissor(frameX + 1, frameY + 1, frameX + frameW - 1, frameY + frameH - 1);
        if (ShopQuotes.items(data).isEmpty()) {
            context.drawText(textRenderer, "柜台还没有商品。", frameX + 8, frameY + 8, 0xFFAAAAAA, false);
        } else if (items.isEmpty()) {
            context.drawText(textRenderer, search.isBlank()?"这一类还没有商品。":"未找到匹配名称或 ID 的商品。", frameX + 8, frameY + 8, 0xFFAAAAAA, false);
        }
        for (int index = 0; index < items.size(); index++) {
            int col = index % columns;
            int row = index / columns;
            int cellX = frameX + 4 + col * cellW;
            int cellY = frameY + 4 + row * CELL - scroll;
            if (cellY + CELL < frameY || cellY > frameY + frameH) {
                continue;
            }
            ShopQuotes.Item item = items.get(index);
            context.fill(cellX-2,cellY,cellX+cellW-3,cellY+88,0xff17212b);
            context.fill(cellX-2,cellY,cellX+cellW-3,cellY+1,0xff40566a);
            context.drawItem(icon(item.id()), cellX, cellY + 2);
            context.drawText(textRenderer, textRenderer.trimToWidth(item.name(), cellW - 24), cellX + 20, cellY + 6, 0xFFE8E8E8, false);
            String price = ShopQuotes.due(data, item, currencyId);
            int color = ShopQuotes.UNAVAILABLE.equals(price) ? 0xFFAAAAAA : 0xFFE8D090;
            String stock = ShopQuotes.stock(data, item.id());
            context.drawText(textRenderer, textRenderer.trimToWidth("参考单价：" + price, cellW - 4), cellX, cellY + 20, color, false);
            context.drawText(textRenderer, textRenderer.trimToWidth(stock == null ? "未同步实际库存"
                    : ShopQuotes.outOfStock(data, item.id()) ? "缺货 · 暂停出售" : "库存：" + stock, cellW - 4), cellX, cellY + 32, color, false);
        }
        context.disableScissor();
    }

    private static ItemStack icon(String id) {
        Identifier identifier = Identifier.tryParse(id);
        if (identifier == null || !Registries.ITEM.containsId(identifier)) {
            return ItemStack.EMPTY;
        }
        return new ItemStack(Registries.ITEM.get(identifier));
    }

    private static void frame(DrawContext context, int left, int top, int right, int bottom) {
        context.fill(left, top, right, top + 1, 0xFFC8A060);
        context.fill(left, bottom - 1, right, bottom, 0xFFC8A060);
        context.fill(left, top, left + 1, bottom, 0xFFC8A060);
        context.fill(right - 1, top, right, bottom, 0xFFC8A060);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (drawer != null && drawer.isMouseOver(mouseX, mouseY) && drawer.mouseClicked(mouseX, mouseY, button)) {
            if (drawer.pollToggle()) {
                captureQuantities();
                currencyOpen = !currencyOpen;
                client.execute(this::clearAndInit);
                return true;
            }
            if (drawer.pollPick()) {
                captureQuantities();
                currencyId = drawer.selectedId();
                currencyOpen = false;
                client.execute(this::clearAndInit);
                return true;
            }
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double amount) {
        if (drawer != null && drawer.mouseScrolled(mouseX, mouseY, amount)) {
            return true;
        }
        if (mouseX >= frameX && mouseX < frameX + frameW && mouseY >= frameY && mouseY < frameY + frameH) {
            captureQuantities();
            int columns = ShopQuotes.columns(frameW);
            int rows = (visibleItems().size() + columns - 1) / columns;
            int max = Math.max(0, rows * CELL + 8 - frameH);
            scroll = Math.max(0, Math.min(max, scroll - (int) Math.round(amount * CELL)));
            client.execute(this::clearAndInit);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, amount);
    }

    private void captureQuantities() {
        for (QuantityBox box : quantityFields) {
            quantities.put(box.itemId, box.field.getText());
        }
    }

    private record QuantityBox(String itemId, TextFieldWidget field) {
    }

    @Override
    public boolean shouldPause() {
        return false;
    }
}
