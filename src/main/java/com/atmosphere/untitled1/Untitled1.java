package com.atmosphere.untitled1;

import com.atmosphere.untitled1.heat.HeatConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;

@Mod(Untitled1.MODID)
public class Untitled1 {
    public static final String MODID = "untitled1";

    public Untitled1(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, HeatConfig.SPEC);
    }
}
