package com.giga.nexas.dto.bsdx.spm;

import com.giga.nexas.dto.bsdx.Bsdx;
import lombok.Data;

import java.util.List;

/**
 * @Author 这位同学(Karaik)
 * @Date 2025/3/14
 * @Description Spm
 * 参考自
 * https://github.com/koukdw/Aquarium_tools/blob/main/research/fileformats.md
 */
@Data
public class Spm extends Bsdx {

    private String spmVersion;
    private Integer numPageData;
    private List<SPMPageData> pageData;
    private Integer numImageData;
    private List<SPMImageData> imageData;
    private Integer patPageNum;
    private Integer numAnimData;
    private List<SPMAnimData> animData;

    // Original-file exports can contain additional records after the animation table.
    // Composed sprites have new page indices and must not inherit donor records.
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
    private byte[] trailingData;

    @Data
    public static class SPMRect {
        private Integer left;
        private Integer top;
        private Integer right;
        private Integer bottom;
    }

    @Data
    public static class SPMChipData {
        private Integer imageNo;
        private SPMRect dstRect;
        private Integer chipWidth;
        private Integer chipHeight;
        private SPMRect srcRect;
        private Long drawOption;
        private byte unk5; // SPM2.02
        private Long drawOptionValue;
        private Integer option;
    }

    @Data
    public static class SPMPageData {
        private Integer numChipData;
        private Integer pageWidth;
        private Integer pageHeight;
        private SPMRect pageRect;
        private Long pageOption;
        private Integer rotateCenterX;
        private Integer rotateCenterY;
        private Long hitFlag;
        private byte unk3; // SPM2.02
        private List<SPMHitArea> hitRects;
        private List<SPMChipData> chipData;
    }

    @Data
    public static class SPMHitArea {
        private Integer unk0;
        private SPMRect hitRect;
        private Integer unk1;
        private Integer unk2;
    }

    @Data
    public static class SPMImageData {
        private String imageName;
    }

    @Data
    public static class SPMPatData {
        private Integer waitFrame;
        private List<Integer> pageNo; // size = patPageNum
    }

    @Data
    public static class SPMAnimData {
        private String animName;
        private Integer numPat;
        private Integer animRotateDirection;
        private Integer animReverseDirection;
        private List<SPMPatData> patData; // size = numPat & 65535
    }

    @Data
    public static class SPMTailData {

    }

}
