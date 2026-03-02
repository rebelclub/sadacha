package com.example.waiter.config;

public class RestaurantConfig {
       
    // ======================== SERVER SOZLAMALARI ========================

    // LAN / ishlab turgan rejim (kompyuterning lokal tarmoqdagi statik IP manzili)
    public static final String STATIC_SERVER_IP = "192.168.1.98";
//    public static final String STATIC_SERVER_IP = "192.168.139.244";

    // Emulator test rejimi (LDPlayer tavsiya): `adb reverse` yoqilgan bo‘lsa 127.0.0.1 orqali kompyuterdagi serverga ulanadi.
    // (Agar Android Studio AVD bo‘lsa: 10.0.2.2 ishlatiladi)
    public static final String EMULATOR_SERVER_IP = "127.0.0.1";

    // true  -> emulator rejimi (adb reverse kerak, server IP = EMULATOR_SERVER_IP)
    // false -> LAN rejimi (server IP = STATIC_SERVER_IP)

    public static final boolean USE_EMULATOR = false;
//    public static final boolean USE_EMULATOR = true;

    public static final String SERVER_IP = USE_EMULATOR ? EMULATOR_SERVER_IP : STATIC_SERVER_IP;
    public static final int API_PORT = 8000;
    public static final String API_BASE_URL = "http://" + SERVER_IP + ":" + API_PORT + "/";


        public static final java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newSingleThreadExecutor();

        public static void runInBackground(Runnable backgroundTask, Runnable uiCallback) {
            executor.execute(() -> {
                if (backgroundTask != null) backgroundTask.run();
                if (uiCallback != null) {
                    android.os.Handler mainHandler = new android.os.Handler(android.os.Looper.getMainLooper());
                    mainHandler.post(uiCallback);
                }
            });
        }

    // ======================== OSHXONA BO'LIMLARI ========================
    public static final DepartmentConfig[] DEPARTMENTS = {
        new DepartmentConfig(1, "Заказ"),
        new DepartmentConfig(2, "Салат"),
        new DepartmentConfig(3, "Чойхона"),
        new DepartmentConfig(4, "Шашлик"),
        new DepartmentConfig(5, "Сомса"),
        new DepartmentConfig(6, "Ош"),
        new DepartmentConfig(7, "Добавка"),
        new DepartmentConfig(8, "Евро"),
        new DepartmentConfig(9, "Уйгур   Миллий"),
        new DepartmentConfig(10, "Магазин"),
        new DepartmentConfig(11, "Жой учун"),
        new DepartmentConfig(12, "+")
    };

    // ======================== STOL TURLARI VA RAQAMLARI ========================

    // TABLE_TYPES faqat Androidda, o'zgarmas holda ishlatiladi
    public static final TableTypeConfig[] TABLE_TYPES = {
            // id,   name,     uiMin, uiMax, dbOffset
            new TableTypeConfig(1, "Кабина",   1, 35,   0),
            new TableTypeConfig(2, "Стол", 36, 100, 0),
            new TableTypeConfig(3, "Кабина",    101, 400, 0)
    };

    public static final int TAKEAWAY_TABLE_NUMBER = 0;
    public static final String TAKEAWAY_NAME = "С собой";

    
    public static final int WAITER_PERCENTAGE = 10;

    
    // ======================== "JOYGA HAQ" STOLLAR SOZLAMALARI ========================

    public static final int SEAT_CHARGE_START = 101;
    public static final int SEAT_CHARGE_END = 400;
    public static final String SEAT_CHARGE_LABEL = "За кабину";

    public static boolean isSeatChargeTable(int tableNumber) {
        if (SEAT_CHARGE_START < 0 || SEAT_CHARGE_END < 0) {
            return false;
        }
        return (tableNumber >= 1 && tableNumber <= 35)
                || (tableNumber >= SEAT_CHARGE_START && tableNumber <= SEAT_CHARGE_END);
    }

    // ======================== HELPER METODLAR ========================


    public static void clearLargeObjects(Object... objects) {
        for (int i = 0; i < objects.length; i++) {
            if (objects[i] instanceof java.util.List) {
                ((java.util.List) objects[i]).clear();
            } else {
                objects[i] = null;
            }
        }
    }


    public static String formatTableDisplay(int tableNumber) {
        if (tableNumber == TAKEAWAY_TABLE_NUMBER) {
            return TAKEAWAY_NAME;
        }

        for (TableTypeConfig config : TABLE_TYPES) {
            int realStart = config.offset + config.startNumber;
            int realEnd = config.offset + config.endNumber;

            if (tableNumber >= realStart && tableNumber <= realEnd) {
                int displayNumber = tableNumber - config.offset;
                return config.name + ": " + displayNumber;
            }
        }

        return "Noma'lum: " + tableNumber;
    }


    public static TableTypeConfig getTableTypeById(int typeId) {
        for (TableTypeConfig config : TABLE_TYPES) {
            if (config.id == typeId) {
                return config;
            }
        }
        return null;
    }


    public static String[] getTableTypeNames() {
        String[] names = new String[TABLE_TYPES.length + 1];
        names[0] = TAKEAWAY_NAME;
        for (int i = 0; i < TABLE_TYPES.length; i++) {
            names[i + 1] = TABLE_TYPES[i].name;
        }
        return names;
    }


    public static int calculateTableNumber(int typeId, int userEnteredNumber) {
        TableTypeConfig config = getTableTypeById(typeId);
        if (config == null) {
            return -1;
        }
        return config.offset + userEnteredNumber;
    }


    // ======================== INNER CLASSES ========================


    public static class DepartmentConfig {
        public final int id;
        public final String name;

        public DepartmentConfig(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }


    public static class TableTypeConfig {
            public int min;
            public int max;
        public int id;
        public String name;
        // min/max redundant, startNumber/endNumber ishlatiladi
        public int offset;
        // For backward compatibility
        public int startNumber;
        public int endNumber;

        public TableTypeConfig() {}

        public TableTypeConfig(int id, String name, int startNumber, int endNumber, int offset) {
            this.id = id;
            this.name = name;
            this.startNumber = startNumber;
            this.endNumber = endNumber;
            this.offset = offset;
            this.min = startNumber;
            this.max = endNumber;
        }
    }
    }

