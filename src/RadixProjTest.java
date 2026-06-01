import java.io.*;
import java.nio.file.Files;
import java.nio.file.Paths;
import student.TestCase;

/**
 * This class was designed to test the Radix class by generating a random
 * ascii and binary file, sorting both and then checking each one with a file
 * checker.
 *
 * @author Shreyas Bera (shreyas21)
 * @author Jason Bruno (jasonb19)
 * @version 10/27/25
 */
public class RadixProjTest extends TestCase {
    private CheckFile fileChecker;
    private FileGenerator gen;

    /**
     * This method sets up the tests that follow.
     */
    public void setUp() {
        fileChecker = new CheckFile();
        gen = new FileGenerator();

    }


    /**
     * Fail a sort of an unsorted binary file
     *
     * @throws Exception
     *             either a IOException or FileNotFoundException
     */
    public void testFailSort() throws Exception {
        FileGenerator it = new FileGenerator();
        it.generateFile("input.txt", 1, "b");
        assertFalse(fileChecker.checkFile("input.txt"));

    }


    /**
     * Test 5 blocks
     *
     * @throws Exception
     *             either a IOException or FileNotFoundException
     */
    public void testFiveBlocks() throws Exception {
        FileGenerator newGen = new FileGenerator();
        newGen.generateFile("test5.bin", 5, "b");
        RadixProj.main(new String[] { "test5.bin", "stats5.txt" });
        assertTrue(fileChecker.checkFile("test5.bin"));

    }


    /**
     * Test 
     *
     * @throws Exception
     *             either a IOException or FileNotFoundException
     */
    public void testAscii() throws Exception {
        FileGenerator newGen = new FileGenerator();
        newGen.generateFile("testascii.bin", 5, "a");
        RadixProj.main(new String[] { "testascii.bin", "statsascii.txt" });
        assertTrue(fileChecker.checkFile("testascii.bin"));
    }


    /**
     *Test One Block
     *
     * @throws Exception
     *             either a IOException or FileNotFoundException
     */
    public void testOneBlock() throws Exception {
        FileGenerator newGen = new FileGenerator();
        newGen.generateFile("test1.bin", 1, "b");
        RadixProj.main(new String[] { "test1.bin", "stats1.txt" });
        assertTrue(fileChecker.checkFile("test1.bin"));
        
        
    }
    
    
    /**
     * Tests the getter methods in radix. This was made with the help of chatGPT
     * as we could not figure out how to write this method to access the reads
     * and writes like this
     * 
     * @throws Exception
     *             either a IOException or FileNotFoundException
     */
    public void testDiskCounters() throws Exception {
        String inputFile = "small.bin";
        String statsFile = "stats.txt";
        
        gen.generateFile(inputFile, 10, "b"); // small file within memory

        RandomAccessFile file = new RandomAccessFile(inputFile, "rw");
        PrintWriter writer = new PrintWriter(new FileWriter(statsFile, true));

        Radix radix = new Radix(file, writer);

        // Found these will be the numbers
        assertEquals(radix.getReads(), 84);
        assertEquals(radix.getWrites(), 892);


        file.close();
        writer.close();
    }


}
