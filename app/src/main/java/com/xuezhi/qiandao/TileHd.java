package com.xuezhi.qiandao;

import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase;
import org.osmdroid.util.MapTileIndex;

/** 高德瓦片（免 key，国内快） */
public class TileHd extends OnlineTileSourceBase {
    public TileHd() { super("Gaode", 3, 18, 256, ".png", new String[]{""}); }
    @Override public String getTileURLString(long idx) {
        int z = MapTileIndex.getZoom(idx);
        int x = MapTileIndex.getX(idx);
        int y = MapTileIndex.getY(idx);
        int s = 1 + Math.abs(x + y) % 4;
        return "https://webrd0" + s + ".is.autonavi.com/appmaptile?lang=zh_cn"
                + "&size=1&scale=1&style=8&x=" + x + "&y=" + y + "&z=" + z;
    }
}