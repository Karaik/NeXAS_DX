package com.giga.nexas.dto.bsdx.spm.generator;

import cn.hutool.core.io.FileUtil;
import com.giga.nexas.dto.bsdx.BsdxGenerator;
import com.giga.nexas.dto.bsdx.spm.Spm;
import com.giga.nexas.io.BinaryWriter;

import java.io.BufferedOutputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * @Author 这位同学(Karaik)
 * @Date 2025/5/13
 * @Description SpmGenerator
 */
public class SpmGenerator implements BsdxGenerator<Spm> {
    private static final String SPM_VERSION_202 = "SPM VER-2.02";

    @Override
    public String supportExtension() {
        return "spm";
    }

    @Override
    public void generate(String path, Spm spm, String charset) throws IOException {
        FileUtil.mkdir(FileUtil.getParent(path, 1));

        try (OutputStream os = new BufferedOutputStream(new FileOutputStream(path));
             BinaryWriter writer = new BinaryWriter(os, charset)) {

            // 写入版本
            writer.writeNullTerminatedString(spm.getSpmVersion());
            boolean version202 = SPM_VERSION_202.equals(spm.getSpmVersion());

            // 写入页面数据
            writer.writeInt(spm.getNumPageData());
            for (Spm.SPMPageData page : spm.getPageData()) {
                writePageData(writer, page, version202);
            }

            writer.writeInt(spm.getNumImageData());
            for (Spm.SPMImageData image : spm.getImageData()) {
                writer.writeNullTerminatedString(image.getImageName());
            }

            writer.writeInt(spm.getPatPageNum());
            writer.writeInt(spm.getNumAnimData());
            for (Spm.SPMAnimData anim : spm.getAnimData()) {
                writeAnimData(writer, anim, spm.getPatPageNum());
            }
            if (spm.getTrailingData() != null) writer.writeBytes(spm.getTrailingData());
        }
    }

    private void writePageData(BinaryWriter writer, Spm.SPMPageData page, boolean version202) throws IOException {
        writer.writeInt(page.getNumChipData());
        writer.writeInt(page.getPageWidth());
        writer.writeInt(page.getPageHeight());
        writeRect(writer, page.getPageRect());
        writer.writeInt(page.getPageOption().intValue());
        writer.writeInt(page.getRotateCenterX());
        writer.writeInt(page.getRotateCenterY());
        writer.writeInt(page.getHitFlag().intValue());

        if (version202) writer.writeByte(page.getUnk3());

        for (Spm.SPMHitArea hitArea : page.getHitRects()) {
            writeHitArea(writer, hitArea);
        }

        for (Spm.SPMChipData chip : page.getChipData()) {
            writeChipData(writer, chip, version202);
        }
    }

    private void writeRect(BinaryWriter writer, Spm.SPMRect rect) throws IOException {
        writer.writeInt(rect.getLeft());
        writer.writeInt(rect.getTop());
        writer.writeInt(rect.getRight());
        writer.writeInt(rect.getBottom());
    }

    private void writeHitArea(BinaryWriter writer, Spm.SPMHitArea hitArea) throws IOException {
        writer.writeInt(hitArea.getUnk0());
        writeRect(writer, hitArea.getHitRect());
        writer.writeInt(hitArea.getUnk1());
        writer.writeInt(hitArea.getUnk2());
    }

    private void writeChipData(BinaryWriter writer, Spm.SPMChipData chip, boolean version202) throws IOException {
        writer.writeInt(chip.getImageNo());
        writeRect(writer, chip.getDstRect());
        writer.writeInt(chip.getChipWidth());
        writer.writeInt(chip.getChipHeight());
        writeRect(writer, chip.getSrcRect());
        writer.writeInt(chip.getDrawOption().intValue());

        if (version202) writer.writeByte(chip.getUnk5());

        writer.writeInt(chip.getDrawOptionValue().intValue());
        writer.writeInt(chip.getOption());
    }

    private void writeAnimData(BinaryWriter writer, Spm.SPMAnimData anim, int patPageNum) throws IOException {
        writer.writeNullTerminatedString(anim.getAnimName());
        Integer numPat = anim.getNumPat();
        int patCount = numPat != null ? numPat : (anim.getPatData() == null ? 0 : anim.getPatData().size());
        writer.writeInt(patCount);
        writer.writeInt(anim.getAnimRotateDirection());
        writer.writeInt(anim.getAnimReverseDirection());

        if (anim.getPatData() != null) {
            for (Spm.SPMPatData pat : anim.getPatData()) {
                writePatData(writer, pat, patPageNum);
            }
        }
    }

    private void writePatData(BinaryWriter writer, Spm.SPMPatData pat, int patPageNum) throws IOException {
        writer.writeInt(pat.getWaitFrame());
        for (int i = 0; i < patPageNum; i++) {
            writer.writeInt(pat.getPageNo().get(i));
        }
    }
}
