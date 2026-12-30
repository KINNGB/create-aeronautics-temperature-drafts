package com.atmosphere.untitled1.heat;

/** Все настройки баланса. */
public final class HeatBalance {
    public static final int MAX_VOLUME = 400;          // больше = открытое пространство
    public static final int OUTDOOR_RADIUS = 6;        // радиус обогрева на улице
    public static final double ROOM_PEAK = 22.0;       // прибавка в крошечной комнате, °C
    public static final double ROOM_HALF_VOLUME = 60;  // при таком объёме греет вдвое слабее
    public static final double NEAR_BONUS = 4.0;       // прибавка вплотную к печке
    public static final double OUTDOOR_PEAK = 8.0;     // прибавка у печки на улице
    public static final double LEAK_PER_BLOCK = 0.03;  // штраф за каждый "дырявый" блок
    public static final double HEAT_RATE = 0.05;       // нагрев, 1/с
    public static final double COOL_RATE = 0.012;      // остывание закрытой комнаты, 1/с
    public static final double LEAK_RATE = 0.15;       // утечка при разгерметизации, 1/с

    private HeatBalance() {}
}
