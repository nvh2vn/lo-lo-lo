package musicbox;

/** Thẻ trả status word khác 9000. */
public class ApduException extends Exception {
    public final int sw;
    public ApduException(int sw) { super(String.format("%04X - %s", sw, ApduCommands.describe(sw))); this.sw = sw; }
    /** Số lần thử PIN còn lại nếu sw dạng 63Cx, ngược lại -1. */
    public int triesLeft() { return (sw & 0xFFF0) == 0x63C0 ? sw & 0x0F : -1; }
}
