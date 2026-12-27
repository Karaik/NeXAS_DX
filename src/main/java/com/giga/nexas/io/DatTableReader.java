package com.giga.nexas.io;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.RandomAccess;

import static com.giga.nexas.util.ParserUtil.*;

/** BSDX DAT tables use a little-endian header and have no stored row count. */
public final class DatTableReader {
    private DatTableReader() {}

    public record Table(List<String> columns, List<List<Object>> rows) { }

    /** Java may resolve the name CP932 to an IBM code page that drops Windows characters such as ①. */
    public static String effectiveCharset(String requested) {
        String name = requested == null ? "" : requested.trim();
        return name.isEmpty() || name.equalsIgnoreCase("CP932") ? "windows-31j" : name;
    }

    public static Table read(byte[] data, String name, String charset) {
        if (data == null || data.length < Integer.BYTES) {
            throw invalid(name, "missing column count");
        }
        BinaryReader reader = new BinaryReader(data, effectiveCharset(charset));
        int count = reader.readInt();
        // Validate against the actual bytes before allocating. A fixed cap of 1024 would
        // reject genuine BHE system tables. Multiplying an unchecked count can wrap.
        if (count < 0 || count > reader.remaining() / Integer.BYTES) {
            throw invalid(name, "invalid column count " + count);
        }

        List<String> columns = new ArrayList<>(count);
        int minimumWidth = 0;
        boolean variableWidth = false;
        int knownCount = 0;
        for (int i = 0; i < count; i++) {
            int flag = reader.readInt();
            String type = switch (flag) {
                case DAT_COLUMN_TYPE_STRING -> TYPE_STRING;
                case DAT_COLUMN_TYPE_DATA -> TYPE_INT;
                case DAT_COLUMN_TYPE_INT_NEW -> TYPE_INT_NEW;
                default -> null;
            };
            columns.add(type == null ? Integer.toString(flag) : type);
            if (type != null) {
                knownCount++;
                variableWidth |= TYPE_STRING.equals(type);
                minimumWidth += TYPE_STRING.equals(type) ? 1 : Integer.BYTES;
            }
        }

        List<List<Object>> rows = new ArrayList<>();
        // Header-only files are valid, including BQLevel.dat. With payload, each iteration
        // must read at least one byte, even when every string in a row is empty.
        if (!reader.hasRemaining()) return new Table(columns, rows);
        if (minimumWidth == 0) throw invalid(name, "row data without a readable column");
        if (!variableWidth && reader.remaining() % minimumWidth != 0) {
            throw invalid(name, "incomplete fixed-width row");
        }

        int[] positions = knownCount == count ? null : new int[count];
        List<String> fields = columns;
        if (positions != null) {
            // Legacy unknown flags are numeric column labels with a null, zero-width cell.
            // Retain their positions without expanding thousands of placeholders for every row.
            fields = new ArrayList<>(knownCount);
            for (int i = 0; i < count; i++) {
                String type = columns.get(i);
                boolean known = switch (type) {
                    case TYPE_STRING, TYPE_INT, TYPE_INT_NEW -> true;
                    default -> false;
                };
                positions[i] = known ? fields.size() : -1;
                if (known) fields.add(type);
            }
        }

        String[] sourceLabels = positions == null ? null : columns.toArray(String[]::new);
        try {
            while (reader.hasRemaining()) {
                if (reader.remaining() < minimumWidth) throw invalid(name, "incomplete row " + (rows.size() + 1));
                var row = new ArrayList<Object>(knownCount);
                for (String field : fields) {
                    switch (field) {
                        case TYPE_STRING -> row.add(reader.readNullTerminatedString());
                        case TYPE_INT, TYPE_INT_NEW -> row.add(reader.readInt());
                        default -> throw invalid(name, "unsupported field " + field);
                    }
                }
                rows.add(positions == null ? row : new MixedRow(positions, sourceLabels, row));
            }
        } catch (IndexOutOfBoundsException ex) {
            throw new IllegalArgumentException("Invalid DAT " + name + " at row " + (rows.size() + 1)
                    + ", byte " + reader.getPosition(), ex);
        }
        return new Table(columns, rows);
    }

    private static IllegalArgumentException invalid(String name, String detail) {
        return new IllegalArgumentException("Invalid DAT " + name + " — " + detail);
    }

    /** Only the original parser can identify a zero-width cell. A user-supplied value or a
     * redefined column must go through the regular writer, including its legacy fallback. */
    public static boolean isOriginalPlaceholder(List<?> row, int column, String type) {
        return row instanceof MixedRow mixed && mixed.positions != null
                && column >= 0 && column < mixed.positions.length && mixed.positions[column] < 0
                && mixed.sourceLabels[column].equals(type);
    }

    /** Share one column map across mixed rows. A caller editing a row gets its own mutable copy. */
    private static final class MixedRow extends AbstractList<Object> implements RandomAccess {
        private int[] positions;
        private final String[] sourceLabels;
        private List<Object> values;

        MixedRow(int[] positions, String[] sourceLabels, List<Object> values) {
            this.positions = positions;
            this.sourceLabels = sourceLabels;
            this.values = values;
        }

        @Override public int size() {
            return positions == null ? values.size() : positions.length;
        }

        @Override public Object get(int index) {
            if (positions == null) return values.get(index);
            int cell = positions[index];
            return cell < 0 ? null : values.get(cell);
        }

        @Override public Object set(int index, Object value) {
            if (positions != null && positions[index] >= 0) return values.set(positions[index], value);
            return editable().set(index, value);
        }

        @Override public void add(int index, Object value) {
            editable().add(index, value);
            modCount++;
        }

        @Override public Object remove(int index) {
            Object value = editable().remove(index);
            modCount++;
            return value;
        }

        private List<Object> editable() {
            if (positions != null) {
                values = new ArrayList<>(this);
                positions = null;
            }
            return values;
        }
    }
}
