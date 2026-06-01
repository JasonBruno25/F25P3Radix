import java.nio.*;
import java.io.*;

/**
 * Implements a file-based Radix Sort with limited working memory.
 * Sorts 8-byte records (4-byte key + 4-byte data) in a binary file
 * using only 900,000 bytes of working memory.
 * Optimized for performance with buffered writes.
 * 
 * @author Shreyas Bera (shreyas21)
 * @author Jason Bruno (jasonb19)
 * @version 10/17/25
 */
public class Radix {
    // AI suggested that these be private static finals instead of just private
    // ints
    // 8 bits are 1 byte
    private static final int RECORD_BITS = 8;

    // size of each block to read and write for
    private static final int BLOCK_SIZE = 4096;

    // 2^8 possible values
    private static final int NUM_BINS = 256;

    // Number of passes needed
    private static final int NUM_PASSES = 4;

    // From spec
    private static final int BYTES_PER_RECORD = 8;

    // From spec
    private static final int MEMORY_POOL_SIZE = 900000;

    // 512 records per block. AI suggested making this / instead of 512
    private static final int RECORDS_PER_BLOCK = BLOCK_SIZE / BYTES_PER_RECORD;

    // file handling
    private RandomAccessFile inputFile;
    private String tempFileName;

    // memory pool
    private byte[] memoryPool;

    // stat tracking
    private PrintWriter stats;
    private long diskReads;
    private long diskWrites;

    /**
     * Create a new Radix object.
     * 
     * @param theFile
     *            The RandomAccessFile to be sorted
     * @param s
     *            The stats PrintWriter
     *
     * @throws IOException
     */
    public Radix(RandomAccessFile theFile, PrintWriter s) throws IOException {
        this.inputFile = theFile;
        this.stats = s;
        this.diskReads = 0;
        this.diskWrites = 0;
        this.tempFileName = "tempSort.bin";

        // allocate memory to the pool
        this.memoryPool = new byte[MEMORY_POOL_SIZE];

        // do the sort
        radixSort();

        // statistics calculations
        long fileLength = inputFile.length();
        int numRecords = (int)(fileLength / BYTES_PER_RECORD);
        int numBlocks = (int)((fileLength + BLOCK_SIZE - 1) / BLOCK_SIZE);

        stats.println("Number of records: " + numRecords);
        stats.println("Number of blocks: " + numBlocks);
        stats.println("Block size: " + BLOCK_SIZE + " bytes");
        stats.println("Disk reads: " + diskReads);
        stats.println("Disk writes: " + diskWrites);
    }


    /**
     * Do a radix sort using 4 passes from LSB to MSB.
     * This is based on the implementation and notes in openDSA
     *
     * @throws IOException
     */
    private void radixSort() throws IOException {
        long fileLength = inputFile.length();

        // do radix from least to most significant byte
        for (int pass = 0; pass < NUM_PASSES; pass++) {
            int bytePosition = pass;
            performPass(bytePosition, fileLength);

            if (pass < NUM_PASSES - 1) {
                swapFiles();
            }
        }

        copyTempToOriginal(fileLength);
    }


    /**
     * Perform one pass of radix sort on a specific byte position.
     * Optimized with buffered writes to minimize disk seeks.
     * 
     * @param bytePosition
     *            Which byte of the key to sort on
     * @param fileLength
     *            Length of the input file
     * @throws IOException
     */
    private void performPass(int bytePosition, long fileLength)
        throws IOException {
        long numRecords = fileLength / BYTES_PER_RECORD;

        // Phase 1: Count occurrences of each bin value
        int[] count = new int[NUM_BINS];
        inputFile.seek(0);

        ByteBuffer readBuffer = ByteBuffer.wrap(memoryPool, 0, BLOCK_SIZE);

        for (long i = 0; i < numRecords; i += RECORDS_PER_BLOCK) {
            int recordsToRead = (int)Math.min(RECORDS_PER_BLOCK, numRecords
                - i);
            int bytesToRead = recordsToRead * BYTES_PER_RECORD;

            inputFile.read(memoryPool, 0, bytesToRead);
            diskReads++;

            readBuffer.rewind();
            for (int j = 0; j < recordsToRead; j++) {
                int key = readBuffer.getInt();
                readBuffer.getInt(); // Skip data

                int byteValue = (key >> (bytePosition * RECORD_BITS)) & 0xFF;
                count[byteValue]++;
            }
        }

        // Phase 2: Convert counts to starting positions (prefix sum)
        long[] startPos = new long[NUM_BINS];
        startPos[0] = 0;
        for (int i = 1; i < NUM_BINS; i++) {
            startPos[i] = startPos[i - 1] + count[i - 1];
        }

        // Create temp output file and write records with buffering
        RandomAccessFile outputFile = new RandomAccessFile(tempFileName, "rw");
        outputFile.setLength(fileLength);

        // Allocate buffer space for bins
        // Reserve first 8KB for reading input blocks
        int availableForBuffers = MEMORY_POOL_SIZE - (2 * BLOCK_SIZE);
        int bufferSizePerBin = availableForBuffers / NUM_BINS;

        // Use memory pool to store bin buffers
        byte[][] binBuffers = new byte[NUM_BINS][];
        int[] binBufferCounts = new int[NUM_BINS];
        long[] binFilePositions = new long[NUM_BINS];

        // Initialize bin buffers and positions
        // Only allocate buffers for bins that have records
        for (int i = 0; i < NUM_BINS; i++) {
            if (count[i] > 0) {
                // Allocate smaller buffer if bin has fewer records
                int neededSize = count[i] * BYTES_PER_RECORD;
                int bufSize = Math.min(bufferSizePerBin, neededSize);
                binBuffers[i] = new byte[bufSize];
            }
            else {
                binBuffers[i] = null; // No buffer needed for empty bins
            }
            binBufferCounts[i] = 0;
            binFilePositions[i] = startPos[i] * BYTES_PER_RECORD;
        }

        // Distribute records to bins with buffering
        inputFile.seek(0);

        // Use a separate read buffer to avoid conflicts
        byte[] readBlock = new byte[BLOCK_SIZE];
        ByteBuffer readBuf = ByteBuffer.wrap(readBlock);

        for (long i = 0; i < numRecords; i += RECORDS_PER_BLOCK) {
            int recordsToRead = (int)Math.min(RECORDS_PER_BLOCK, numRecords
                - i);
            int bytesToRead = recordsToRead * BYTES_PER_RECORD;

            inputFile.read(readBlock, 0, bytesToRead);
            diskReads++;

            readBuf.rewind();

            for (int j = 0; j < recordsToRead; j++) {
                int key = readBuf.getInt();
                int data = readBuf.getInt();

                int binIndex = (key >> (bytePosition * RECORD_BITS)) & 0xFF;

                // Skip if bin buffer doesn't exist (shouldn't happen but safety
                // check)
                if (binBuffers[binIndex] == null) {
                    continue;
                }

                // Add record to bin's buffer
                byte[] binBuf = binBuffers[binIndex];
                int bufPos = binBufferCounts[binIndex];

                // Check if buffer has space
                if (bufPos + BYTES_PER_RECORD > binBuf.length) {
                    // Flush buffer
                    outputFile.seek(binFilePositions[binIndex]);
                    outputFile.write(binBuf, 0, bufPos);
                    diskWrites++;
                    binFilePositions[binIndex] += bufPos;
                    binBufferCounts[binIndex] = 0;
                    bufPos = 0;
                }

                // Write key and data to buffer
                ByteBuffer bb = ByteBuffer.wrap(binBuf, bufPos,
                    BYTES_PER_RECORD);
                bb.putInt(key);
                bb.putInt(data);

                binBufferCounts[binIndex] += BYTES_PER_RECORD;
            }
        }

        // Get rid of unused remaining data
        for (int i = 0; i < NUM_BINS; i++) {
            if (binBufferCounts[i] > 0) {
                outputFile.seek(binFilePositions[i]);
                outputFile.write(binBuffers[i], 0, binBufferCounts[i]);
                diskWrites++;
            }
        }

        outputFile.close();
    }


    /**
     * Swap the input and output files for the next pass.
     * Copies temp output back to input file.
     * 
     * @throws IOException
     */
    private void swapFiles() throws IOException {
        // Check if temp file exists
        File tempFile = new File(tempFileName);
        if (!tempFile.exists()) {
            throw new IOException("Temp file does not exist: " + tempFileName);
        }

        // Copy temp file contents to input file
        RandomAccessFile tempInput = new RandomAccessFile(tempFileName, "r");
        inputFile.seek(0);
        tempInput.seek(0);

        long bytesRemaining = tempInput.length();
        while (bytesRemaining > 0) {
            int bytesToCopy = (int)Math.min(MEMORY_POOL_SIZE, bytesRemaining);
            tempInput.read(memoryPool, 0, bytesToCopy);
            diskReads++;
            inputFile.write(memoryPool, 0, bytesToCopy);
            diskWrites++;
            bytesRemaining -= bytesToCopy;
        }

        // close the file seems to fix the issue of data corrupting
        tempInput.close();

    }


    /**
     * Copy the final sorted temp file back to the original file.
     * 
     * @param fileLength
     *            Length of the file
     * @throws IOException
     */
    private void copyTempToOriginal(long fileLength) throws IOException {
        RandomAccessFile tempFile = new RandomAccessFile(tempFileName, "r");
        inputFile.seek(0);
        tempFile.seek(0);

        long bytesRemaining = fileLength;
        while (bytesRemaining > 0) {
            int bytesToCopy = (int)Math.min(MEMORY_POOL_SIZE, bytesRemaining);
            tempFile.read(memoryPool, 0, bytesToCopy);
            diskReads++;
            inputFile.write(memoryPool, 0, bytesToCopy);
            diskWrites++;
            bytesRemaining -= bytesToCopy;
        }

        tempFile.close();
        new File(tempFileName).delete();
    }


    /**
     * Getter for diskReads
     * 
     * @return number of disReads
     */
    public long getReads() {
        return diskReads;
    }


    /**
     * Getter for diskWrites
     * 
     * @return number of diskWrites
     */
    public long getWrites() {
        return diskWrites;
    }
}
