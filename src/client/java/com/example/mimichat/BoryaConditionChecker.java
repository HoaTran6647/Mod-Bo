package com.example.mimichat;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.AxeItem;
import net.minecraft.item.BowItem;
import net.minecraft.item.ItemStack;
import net.minecraft.item.PickaxeItem;
import net.minecraft.item.SwordItem;
import net.minecraft.text.Text;

public class BoryaConditionChecker {

    // Hàm gọi khi người chơi gõ lệnh rủ đi săn (vd: "đi săn", "kiếm đồ ăn", "săn thịt")
    public static boolean handleHuntRequest(PlayerEntity player, BoryaEntity borya) {
        // 1. Kiểm tra trạng thái hoảng sợ / nguy hiểm
        if (borya.isHidingFromEnemy() || borya.getHealth() < borya.getMaxHealth() * 0.4f) {
            sendBoryaChat(player, "Ngoài kia nguy hiểm quá, mình đang sợ nên không dám đi săn đâu!");
            return false;
        }

        // 2. Kiểm tra đói bụng / năng lượng thấp
        if (borya.getHunger() < 6 || borya.getEnergy() < 20) {
            sendBoryaChat(player, "Bụng mình đói meo rồi, cho mình ăn chút gì lấy sức rồi mới đi săn được!");
            return false;
        }

        // 3. Kiểm tra đã mở khóa kỹ năng Săn bắn chưa
        if (!borya.hasSkill("hunting")) {
            sendBoryaChat(player, "Mình chưa mở khóa kỹ năng săn bắn đâu, bạn nâng cấp cho mình trước nhé!");
            return false;
        }

        // 4. Kiểm tra trong túi đồ có vũ khí (Kiếm / Rìu / Cung) chưa
        if (!hasWeapon(borya)) {
            sendBoryaChat(player, "Tay không sao đi săn được? Bạn mở túi đưa cho mình cây kiếm hoặc rìu đã nhé!");
            return false;
        }

        // 5. Kiểm tra túi đồ còn ô trống để nhặt thịt không
        if (isInventoryFull(borya)) {
            sendBoryaChat(player, "Túi đồ của mình đầy cứng rồi, không nhét thêm thịt được nữa. Bạn dọn bớt giúp mình nha!");
            return false;
        }

        // Đủ hết điều kiện -> Đồng ý và bật chế độ Đi săn ngay lập tức
        sendBoryaChat(player, "Ok luôn! Đủ đồ nghề rồi, để mình chạy đi săn ít thịt về cho cả hai nhé!");
        borya.setTask("HUNTING"); // Kích hoạt hành vi đi săn của Borya
        return true;
    }

    // Hàm gọi khi người chơi rủ đi đào mỏ / xuống hầm
    public static boolean handleMineRequest(PlayerEntity player, BoryaEntity borya) {
        // 1. Kiểm tra đã có nhà chưa
        if (!borya.hasHome()) {
            sendBoryaChat(player, "Mình chưa có nhà mà! Bạn xây xong nhà rồi mình mới xuống hầm cùng bạn được.");
            return false;
        }

        // 2. Kiểm tra kỹ năng Khai mỏ / Hết sợ bóng tối
        if (!borya.hasSkill("mining")) {
            sendBoryaChat(player, "Mình chưa mở khóa kỹ năng khai mỏ đâu, bạn nâng cấp cho mình trước nhé!");
            return false;
        }
        if (borya.isAfraidOfDark() && !borya.hasSkill("no_fear_dark")) {
            sendBoryaChat(player, "Dưới hầm tối om à, mình sợ lắm! Bạn nâng cấp kỹ năng hết sợ bóng tối cho mình đi!");
            return false;
        }

        // 3. Kiểm tra có Cúp (Pickaxe) trong túi chưa
        if (!hasPickaxe(borya)) {
            sendBoryaChat(player, "Mình chưa có cúp đào đá! Bạn đưa cho mình một cây cúp trước nhé!");
            return false;
        }

        // Đủ điều kiện -> Đồng ý và đi theo / đào mỏ
        sendBoryaChat(player, "Sẵn sàng rồi! Đi xuống hầm đào quặng thôi!");
        borya.setTask("MINING");
        return true;
    }

    // --- Các hàm phụ trợ quét túi đồ của Borya ---

    private static boolean hasWeapon(BoryaEntity borya) {
        for (int i = 0; i < borya.getInventory().size(); i++) {
            ItemStack stack = borya.getInventory().getStack(i);
            if (!stack.isEmpty() && (stack.getItem() instanceof SwordItem
                    || stack.getItem() instanceof AxeItem
                    || stack.getItem() instanceof BowItem)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPickaxe(BoryaEntity borya) {
        for (int i = 0; i < borya.getInventory().size(); i++) {
            ItemStack stack = borya.getInventory().getStack(i);
            if (!stack.isEmpty() && stack.getItem() instanceof PickaxeItem) {
                return true;
            }
        }
        return false;
    }

    private static boolean isInventoryFull(BoryaEntity borya) {
        for (int i = 0; i < borya.getInventory().size(); i++) {
            if (borya.getInventory().getStack(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static void sendBoryaChat(PlayerEntity player, String message) {
        player.sendMessage(Text.literal("§d[Borya]: §f" + message), false);
    }
}
