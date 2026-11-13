package org.overengineer.fastcraftbook;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;

@Mod(value = FastCraftBook.MOD_ID, dist = Dist.CLIENT)
public final class FastCraftBook {
    public static final String MOD_ID = "fastcraftbook";

    public FastCraftBook(IEventBus modBus) {
    }
}
