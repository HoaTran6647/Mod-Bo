package com.example.mimichat;

import net.minecraft.block.Block;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.inventory.Inventory;
import net.minecraft.item.*;
import net.minecraft.util.Hand;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Map;

public final class BoryaConditionChecker {
    public static String checkActionCondition(Entity buddy, String action) {
        if (!(buddy instanceof LivingEntity living)) return null;
        if (living.getHealth() < living.getMaxHealth() * 0.35f)
            return "Mình đang bị thương nặng quá, bạn hồi máu cho mình trước rồi mình mới đi làm được!";
        if (checkFlag(buddy, "fear", "afraid", "hide", "panic", "flee"))
            return "Ngoài kia tối với nhiều quái nguy hiểm lắm, mình đang sợ nên chưa dám đi đâu!";
        int hunger = readNumber(buddy, "hunger", "food");
        if (hunger >= 0 && hunger <= 4)
            return "Bụng mình đói meo rồi, cho mình ăn chút gì lấy sức trước đã nhé!";
        int energy = readNumber(buddy, "energy", "stamina");
        if (energy >= 0 && energy <= 15)
            return "Mình mệt lử rồi hết năng lượng rồi, cho mình nghỉ ngơi chút đi mà!";

        return switch (action) {
            case "food" -> {
                if (!hasSkill(buddy, "hunt", "combat", "attack", "boy"))
                    yield "Mình chưa mở khóa kỹ năng Chiến đấu (Бой) đâu! Bạn nâng cấp nhánh này (phím K) trước nhé!";
                if (!hasTool(living, buddy, "weapon"))
                    yield "Mình chưa có vũ khí nào cả! Bạn đưa cho mình cây kiếm hoặc rìu để mình đi săn nhé!";
                if (isInvFull(buddy))
                    yield "Túi đồ của mình đầy cứng rồi, không nhét thêm thịt được nữa. Bạn dọn bớt giúp mình nha!";
                yield null;
            }
            case "mine" -> {
                if (!hasHome(buddy))
                    yield "Mình chưa có nhà mà! Bạn xây nhà và đặt giường xong rồi mình mới xuống hầm cùng bạn được.";
                if (!hasSkill(buddy, "mine", "mining", "dig", "shakhta"))
                    yield "Mình chưa mở khóa kỹ năng Khai mỏ (Шахта) đâu! Bạn nâng cấp nhánh này (phím K) trước nhé!";
                if (!hasTool(living, buddy, "pickaxe"))
                    yield "Mình chưa có công cụ đào đá! Bạn đưa cho mình một cây cúp để mình xuống hầm đào quặng nhé!";
                if (isInvFull(buddy))
                    yield "Túi đồ của mình chật cứng rồi, không chứa thêm quặng được nữa đâu!";
                yield null;
            }
            case "wood" -> {
                if (!hasSkill(buddy, "wood", "chop", "lumber", "borya"))
                    yield "Mình chưa mở khóa bậc dùng rìu trong bảng Borya (Боря) đâu! Bạn nâng cấp (phím K) trước nhé!";
                if (!hasTool(living, buddy, "axe"))
                    yield "Mình chưa có công cụ chặt cây! Bạn đưa cho mình một cái rìu để mình đi đốn gỗ nhé!";
                if (isInvFull(buddy))
                    yield "Túi đồ của mình đầy rồi, bạn lấy bớt đồ ra rồi mình đi chặt gỗ tiếp cho!";
                yield null;
            }
            case "fish" -> {
                if (!hasSkill(buddy, "fish", "fishing", "borya"))
                    yield "Mình chưa mở khóa kỹ năng Câu cá trong bảng Borya (Боря) đâu! Bạn nâng cấp (phím K) trước nha!";
                if (!hasTool(living, buddy, "rod"))
                    yield "Mình chưa có cần câu cá! Bạn đưa cho mình một cái cần câu để mình ra sông câu cá nhé!";
                yield null;
            }
            case "farm" -> {
                if (!hasSkill(buddy, "farm", "garden", "crop", "sadovnichestvo"))
                    yield "Mình chưa mở khóa kỹ năng Trồng trọt (Садовничество) đâu! Bạn nâng cấp nhánh này (phím K) trước nhé!";
                if (!hasTool(living, buddy, "hoe"))
                    yield "Mình chưa có cuốc làm ruộng! Bạn đưa cho mình một cái cuốc để mình đi trồng trọt nhé!";
                yield null;
            }
            case "breed" -> {
                if (!hasSkill(buddy, "breed", "animal", "husbandry", "zhivotnovodstvo"))
                    yield "Mình chưa mở khóa kỹ năng Chăn nuôi (Животноводство) đâu! Bạn nâng cấp nhánh này (phím K) trước nhé!";
                if (!hasTool(living, buddy, "feed"))
                    yield "Mình chưa có thức ăn cho vật nuôi! Bạn đưa cho mình ít lúa mì, cà rốt hoặc hạt giống để mình đi chăn nuôi nhé!";
                yield null;
            }
            case "build" -> {
                if (!hasSkill(buddy, "build", "construct", "stroitelstvo"))
                    yield "Mình chưa mở khóa kỹ năng Xây dựng (Строительство) đâu! Bạn nâng cấp nhánh này (phím K) trước nhé!";
                if (!hasTool(living, buddy, "blocks"))
                    yield "Mình chưa có vật liệu xây dựng! Bạn đưa cho mình ít gỗ hoặc đá khối để mình bắt tay vào xây nhé!";
                yield null;
            }
            default -> null;
        };
    }

    private static boolean checkFlag(Entity b, String... kws) {
        try {
            for (Field f : b.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                String n = f.getName().toLowerCase();
                Object v = f.get(b);
                if (v instanceof Boolean bool && bool) for (String k : kws) if (n.contains(k)) return true;
                if (v != null && (n.contains("task") || n.contains("state") || n.contains("action")))
                    for (String k : kws) if (v.toString().toLowerCase().contains(k)) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static int readNumber(Entity b, String... kws) {
        try {
            for (Method m : b.getClass().getMethods())
                if (m.getParameterCount() == 0 && Number.class.isAssignableFrom(m.getReturnType()))
                    for (String k : kws) if (m.getName().toLowerCase().contains(k)) return ((Number) m.invoke(b)).intValue();
            for (Field f : b.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                for (String k : kws) if (f.getName().toLowerCase().contains(k) && f.get(b) instanceof Number num) return num.intValue();
            }
        } catch (Exception ignored) {}
        return -1;
    }

    private static boolean hasHome(Entity b) {
        try {
            for (Field f : b.getClass().getDeclaredFields()) {
                if (f.getName().toLowerCase().contains("home")) {
                    f.setAccessible(true);
                    Object v = f.get(b);
                    if (v instanceof Boolean bool) return bool;
                    return v != null && !v.toString().equals("Optional.empty");
                }
            }
        } catch (Exception ignored) {}
        return true;
    }

    private static boolean hasSkill(Entity b, String... kws) {
        try {
            for (Field f : b.getClass().getDeclaredFields()) {
                String n = f.getName().toLowerCase();
                if (n.contains("skill") || n.contains("upgrade") || n.contains("perk")) {
                    f.setAccessible(true);
                    Object v = f.get(b);
                    if (v instanceof Collection<?> col) {
                        for (Object o : col) for (String k : kws) if (o.toString().toLowerCase().contains(k)) return true;
                        return false;
                    }
                    if (v instanceof Map<?, ?> map) {
                        for (var e : map.entrySet()) for (String k : kws) if (e.getKey().toString().toLowerCase().contains(k))
                            return !(e.getValue() instanceof Boolean bool) ? (!(e.getValue() instanceof Number num) || num.intValue() > 0) : bool;
                        return false;
                    }
                }
            }
        } catch (Exception ignored) {}
        return true;
    }

    private static boolean hasTool(LivingEntity l, Entity b, String type) {
        if (match(l.getStackInHand(Hand.MAIN_HAND), type) || match(l.getStackInHand(Hand.OFF_HAND), type)) return true;
        Inventory inv = getInv(b);
        if (inv == null) return true;
        for (int i = 0; i < inv.size(); i++) if (match(inv.getStack(i), type)) return true;
        return false;
    }

    private static boolean isInvFull(Entity b) {
        Inventory inv = getInv(b);
        if (inv == null) return false;
        for (int i = 0; i < inv.size(); i++) if (inv.getStack(i).isEmpty()) return false;
        return true;
    }

    private static Inventory getInv(Entity b) {
        try {
            for (Field f : b.getClass().getDeclaredFields()) {
                f.setAccessible(true);
                if (f.get(b) instanceof Inventory inv) return inv;
            }
            for (Method m : b.getClass().getMethods())
                if (m.getParameterCount() == 0 && Inventory.class.isAssignableFrom(m.getReturnType())) return (Inventory) m.invoke(b);
        } catch (Exception ignored) {}
        return null;
    }

    private static boolean match(ItemStack s, String type) {
        if (s == null || s.isEmpty()) return false;
        Item i = s.getItem();
        return switch (type) {
            case "weapon" -> i instanceof SwordItem || i instanceof AxeItem || i instanceof BowItem || i instanceof CrossbowItem || i instanceof TridentItem;
            case "pickaxe" -> i instanceof PickaxeItem;
            case "axe" -> i instanceof AxeItem;
            case "rod" -> i instanceof FishingRodItem;
            case "hoe" -> i instanceof HoeItem;
            case "feed" -> i == Items.WHEAT || i == Items.CARROT || i == Items.POTATO || i == Items.BEETROOT || i == Items.WHEAT_SEEDS || i == Items.GOLDEN_CARROT;
            case "blocks" -> i instanceof BlockItem;
            default -> false;
        };
    }
}
