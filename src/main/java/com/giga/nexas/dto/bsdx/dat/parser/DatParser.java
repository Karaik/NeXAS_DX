package com.giga.nexas.dto.bsdx.dat.parser;

import com.giga.nexas.dto.bsdx.BsdxParser;
import com.giga.nexas.dto.bsdx.dat.Dat;
import com.giga.nexas.io.DatTableReader;

public class DatParser implements BsdxParser<Dat> {
    @Override
    public String supportExtension() {
        return "dat";
    }

    @Override
    public Dat parse(byte[] data, String fileName, String charset) {
        var table = DatTableReader.read(data, fileName, charset);
        Dat dat = new Dat();
        dat.setFileName(fileName);
        dat.setColumnCount(table.columns().size());
        dat.setColumnTypes(table.columns());
        dat.setData(table.rows());
        return dat;
    }
}
