import java.io.*;
import java.util.*;

/**
 * Huffman Coding - encode and decode files
 *
 * Usage:
 *   java HuffmanCoding encode <input_file> <output_file>
 *   java HuffmanCoding decode <input_file> <output_file>
 */
public class HuffmanCoding {

    // ─────────────────────────── Node ───────────────────────────

    static class Node implements Comparable<Node> {
        int symbol;      // byte value (0-255), -1 for internal nodes
        long frequency;
        Node left, right;

        Node(int symbol, long frequency) {
            this.symbol = symbol;
            this.frequency = frequency;
        }

        Node(long frequency, Node left, Node right) {
            this.symbol = -1;
            this.frequency = frequency;
            this.left = left;
            this.right = right;
        }

        boolean isLeaf() {
            return left == null && right == null;
        }

        @Override
        public int compareTo(Node o) {
            return Long.compare(this.frequency, o.frequency);
        }
    }

    // ─────────────────────── Build tree ──────────────────────────

    static Node buildTree(long[] freq) {
        PriorityQueue<Node> pq = new PriorityQueue<>();
        for (int i = 0; i < 256; i++) {
            if (freq[i] > 0) pq.add(new Node(i, freq[i]));
        }

        // Edge case: file with only one unique symbol
        if (pq.size() == 1) {
            Node only = pq.poll();
            pq.add(new Node(only.frequency, only, new Node(only.symbol, 0)));
        }

        while (pq.size() > 1) {
            Node a = pq.poll();
            Node b = pq.poll();
            pq.add(new Node(a.frequency + b.frequency, a, b));
        }
        return pq.poll();
    }

    // ──────────────── Generate codes recursively ─────────────────

    static void generateCodes(Node node, String code, String[] codes) {
        if (node == null) return;
        if (node.isLeaf()) {
            codes[node.symbol] = code.isEmpty() ? "0" : code;
            return;
        }
        generateCodes(node.left, code + "0", codes);
        generateCodes(node.right, code + "1", codes);
    }

    // ───────────────────────── ENCODE ────────────────────────────

    static void encode(String inputPath, String outputPath) throws IOException {
        byte[] inputBytes = readAllBytes(inputPath);
        if (inputBytes.length == 0) {
            throw new IOException("Input file is empty.");
        }

        // Count frequencies
        long[] freq = new long[256];
        for (byte b : inputBytes) freq[b & 0xFF]++;

        // Build tree and codes
        Node root = buildTree(freq);
        String[] codes = new String[256];
        generateCodes(root, "", codes);

        // Build bit string
        StringBuilder bits = new StringBuilder();
        for (byte b : inputBytes) bits.append(codes[b & 0xFF]);

        // Pack bits into bytes
        int bitLen = bits.length();
        int extraBits = (8 - bitLen % 8) % 8; // padding at the end
        for (int i = 0; i < extraBits; i++) bits.append('0');
        byte[] encoded = new byte[bits.length() / 8];
        for (int i = 0; i < encoded.length; i++) {
            int val = 0;
            for (int j = 0; j < 8; j++) {
                val = (val << 1) | (bits.charAt(i * 8 + j) - '0');
            }
            encoded[i] = (byte) val;
        }

        // Write output file
        try (DataOutputStream out = new DataOutputStream(
                new BufferedOutputStream(new FileOutputStream(outputPath)))) {

            // --- Header: frequency table ---
            // Count unique symbols
            int unique = 0;
            for (long f : freq) if (f > 0) unique++;
            out.writeInt(unique);           // [4 bytes] number of unique symbols
            for (int i = 0; i < 256; i++) {
                if (freq[i] > 0) {
                    out.writeByte(i);       // [1 byte]  symbol
                    out.writeLong(freq[i]); // [8 bytes] frequency
                }
            }

            // --- Extra bits count (to ignore at end of data) ---
            out.writeInt(extraBits);        // [4 bytes]

            // --- Original length (to verify decode) ---
            out.writeLong(inputBytes.length); // [8 bytes]

            // --- Encoded data ---
            out.write(encoded);
        }

        long origSize = inputBytes.length;
        long compSize = new File(outputPath).length();
        System.out.printf("Encoded: %s → %s%n", inputPath, outputPath);
        System.out.printf("Original: %d bytes | Compressed: %d bytes | Ratio: %.2f%%%n",
                origSize, compSize, 100.0 * compSize / origSize);

        // Print dictionary
        System.out.println("\nDictionary (symbol → code):");
        for (int i = 0; i < 256; i++) {
            if (codes[i] != null) {
                String sym = (i >= 32 && i < 127) ? "'" + (char) i + "'" : String.format("0x%02X", i);
                System.out.printf("  %s (freq=%d) → %s%n", sym, freq[i], codes[i]);
            }
        }
    }

    // ───────────────────────── DECODE ────────────────────────────

    static void decode(String inputPath, String outputPath) throws IOException {
        try (DataInputStream in = new DataInputStream(
                new BufferedInputStream(new FileInputStream(inputPath)))) {

            // Read frequency table
            int unique = in.readInt();
            long[] freq = new long[256];
            for (int i = 0; i < unique; i++) {
                int sym = in.readUnsignedByte();
                long f = in.readLong();
                freq[sym] = f;
            }
            int extraBits = in.readInt();
            long origLength = in.readLong();

            // Read encoded bytes
            byte[] encoded = in.readAllBytes();

            // Rebuild tree
            Node root = buildTree(freq);

            // Decode bits
            try (FileOutputStream out = new FileOutputStream(outputPath)) {
                Node current = root;
                long written = 0;
                outer:
                for (int i = 0; i < encoded.length; i++) {
                    int b = encoded[i] & 0xFF;
                    int bitsInByte = (i == encoded.length - 1) ? (8 - extraBits) : 8;
                    for (int j = 7; j >= 8 - bitsInByte; j--) {
                        int bit = (b >> j) & 1;
                        current = (bit == 0) ? current.left : current.right;
                        if (current.isLeaf()) {
                            out.write(current.symbol);
                            written++;
                            if (written == origLength) break outer;
                            current = root;
                        }
                    }
                }
            }
        }
        System.out.printf("Decoded: %s → %s%n", inputPath, outputPath);
        System.out.printf("Output size: %d bytes%n", new File(outputPath).length());
    }

    // ─────────────────────── Utilities ───────────────────────────

    static byte[] readAllBytes(String path) throws IOException {
        try (FileInputStream fis = new FileInputStream(path)) {
            return fis.readAllBytes();
        }
    }

    // ──────────────────────────  MAIN  ───────────────────────────

    public static void main(String[] args) {
        if (args.length != 3) {
            System.out.println("Usage:");
            System.out.println("  java HuffmanCoding encode <input> <output>");
            System.out.println("  java HuffmanCoding decode <input> <output>");
            System.exit(1);
        }

        String command = args[0].toLowerCase();
        String input = args[1];
        String output = args[2];

        try {
            switch (command) {
                case "encode" -> encode(input, output);
                case "decode" -> decode(input, output);
                default -> {
                    System.err.println("Unknown command: " + command);
                    System.exit(1);
                }
            }
        } catch (IOException e) {
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }
}
