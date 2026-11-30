package dev.jdguo.shop.ui;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;
class ShopCatalogLayoutTest {
    @Test void guiScalesOneThroughFourKeepCardsSearchAndReceiptVisible() {
        for(int[] size:new int[][]{{1280,880},{640,440},{427,294},{320,220}}) {
            int w=size[0],h=size[1],rows=ShopLayout.categoryRows(h);
            assertTrue(ShopLayout.frameW(w)>=130);
            assertTrue(ShopLayout.catalogTop(rows)-22>=30+22*(rows-1)+18);
            assertTrue(ShopLayout.catalogHeight(h,rows)>=ShopLayout.CARD_HEIGHT);
            assertEquals(h-36,ShopLayout.catalogTop(rows)+ShopLayout.catalogHeight(h,rows));
        }
    }
}
