import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;

// Checks the instruction timing table, registers and memory of several
// programs. The expected values were worked out by hand from the rules in
// the README.
//
//   javac -d out src/*.java test/*.java
//   java -cp out TomasuloTest
//
// Run it from the project folder, two tests read test.txt and examples/chain.txt.
public class TomasuloTest {

	static int failures = 0;
	static File dir;

	public static void main(String[] args) throws IOException {
		dir = Files.createTempDirectory("tomasulo-test").toFile();

		defaultProgram();
		reportTestCases();
		exampleProgram();
		chainWithLoadAndStore();
		fiveLoadsFourBuffers();
		otherLatencies();
		badProgram();
		steppingEqualsRun();
		writtenZeroIsShown();
		emptyAndMissingProgram();

		// remove the temporary program and config files
		File[] files = dir.listFiles();
		if (files != null)
			for (File f : files)
				f.delete();
		dir.delete();

		if (failures > 0) {
			System.out.println(failures + " check(s) FAILED");
			System.exit(1);
		}
		System.out.println("all checks passed");
	}

	// test.txt with the default configuration.
	static void defaultProgram() throws IOException {
		Main.setDefaults();
		Main.reset();
		Hello.readData("test.txt");
		Main.start();
		// issue, exec start, exec end, write
		table("default",
				new int[] { 1, 2, 5, 6 },      // L.D F6 100
				new int[] { 2, 3, 6, 7 },      // L.D F2 100
				new int[] { 3, 8, 11, 12 },    // MUL.D F9 F2 F6   waits for the second load, on the bus at 7
				new int[] { 4, 8, 11, 13 },    // SUB.D F8 F2 F6   finishes with the MUL.D, later in the program so it writes second
				new int[] { 5, 13, 16, 17 });  // S.D F9 150       waits for the MUL.D, on the bus at 12
		check("default cycles", Main.clock, 17);
		check("default F9", Main.registerValues[9], 2550.25f);
		check("default F8", Main.registerValues[8], 0f);
		check("default memory 150", Main.data[150], 2550.25f);
		checkIdle("default");
	}

	// examples/chain.txt, the program of the screenshots in the README.
	static void exampleProgram() throws IOException {
		Main.setDefaults();
		Main.reset();
		Hello.readData("examples/chain.txt");
		Main.start();
		check("example cycles", Main.clock, 32);
		check("example line of the first instruction", Main.table.get(0).line, 4);
		check("example F9", Main.registerValues[9], 50.5f);
		check("example memory 200", Main.data[200], 5100.5f);
		checkIdle("example");
	}

	// The three test cases of docs/report.md: two loads and one operation.
	static void reportTestCases() throws IOException {
		String[] ops = { "ADD.D", "MUL.D", "DIV.D" };
		float[] results = { 101f, 2550.25f, 1f };
		for (int i = 0; i < ops.length; i++) {
			run("L.D F6 100\nL.D F2 100\n" + ops[i] + " F9 F2 F6\n", null);
			table("report " + ops[i],
					new int[] { 1, 2, 5, 6 },
					new int[] { 2, 3, 6, 7 },
					new int[] { 3, 8, 11, 12 });
			check("report " + ops[i] + " F9", Main.registerValues[9], results[i]);
		}
	}

	// A chain where each instruction needs the one before, through registers
	// and through memory address 200.
	static void chainWithLoadAndStore() throws IOException {
		run("L.D F1 100\n"
				+ "ADD.D F2 F1 F1\n"
				+ "MUL.D F3 F2 F1\n"
				+ "S.D F3 200\n"
				+ "L.D F4 200\n"
				+ "SUB.D F5 F4 F2\n", null);
		table("chain",
				new int[] { 1, 2, 5, 6 },      // L.D F1 100       L1
				new int[] { 2, 7, 10, 11 },    // ADD.D F2 F1 F1   A1, F1 on the bus at 6
				new int[] { 3, 12, 15, 16 },   // MUL.D F3 F2 F1   M1, F2 on the bus at 11
				new int[] { 4, 17, 20, 21 },   // S.D F3 200       S1, F3 on the bus at 16
				new int[] { 5, 22, 25, 26 },   // L.D F4 200       L2, waits for the store to address 200
				new int[] { 6, 27, 30, 31 });  // SUB.D F5 F4 F2   A2, F4 on the bus at 26
		check("chain stations", Main.table.get(4).name + " " + Main.table.get(5).name, "L2 A2");
		check("chain F2", Main.registerValues[2], 101f);
		check("chain F3", Main.registerValues[3], 5100.5f);
		check("chain memory 200", Main.data[200], 5100.5f);
		check("chain F4", Main.registerValues[4], 5100.5f);
		check("chain F5", Main.registerValues[5], 4999.5f);
		checkIdle("chain");
	}

	// The fifth load has to wait until the first one leaves its buffer in cycle 6.
	static void fiveLoadsFourBuffers() throws IOException {
		run("L.D F1 100\nL.D F2 100\nL.D F3 100\nL.D F4 100\nL.D F5 100\n", null);
		table("five loads",
				new int[] { 1, 2, 5, 6 },
				new int[] { 2, 3, 6, 7 },
				new int[] { 3, 4, 7, 8 },
				new int[] { 4, 5, 8, 9 },
				new int[] { 6, 7, 10, 11 });
		check("five loads buffer", Main.table.get(4).name, "L1");
		check("five loads F5", Main.registerValues[5], 50.5f);
	}

	// The textbook example with its latencies, set through a config file.
	// The DIV.D must use the F6 from the load, not the one the ADD.D writes later.
	static void otherLatencies() throws IOException {
		run("L.D F6 100\n"
				+ "L.D F2 101\n"
				+ "MUL.D F0 F2 F4\n"
				+ "SUB.D F8 F6 F2\n"
				+ "DIV.D F10 F0 F6\n"
				+ "ADD.D F6 F8 F8\n",
				"latency.load = 2\nlatency.add = 2\nlatency.sub = 2\nlatency.mul = 10\nlatency.div = 40\n"
						+ "memory.100 = 4\nmemory.101 = 2.5\nregister.F4 = 2\n");
		table("latencies",
				new int[] { 1, 2, 3, 4 },      // L.D F6 100
				new int[] { 2, 3, 4, 5 },      // L.D F2 101
				new int[] { 3, 6, 15, 16 },    // MUL.D F0 F2 F4   F2 on the bus at 5
				new int[] { 4, 6, 7, 8 },      // SUB.D F8 F6 F2   F6 already written in cycle 4, F2 at 5
				new int[] { 5, 17, 56, 57 },   // DIV.D F10 F0 F6  F0 on the bus at 16
				new int[] { 6, 9, 10, 11 });   // ADD.D F6 F8 F8   F8 on the bus at 8
		check("latencies F0", Main.registerValues[0], 5f);
		check("latencies F8", Main.registerValues[8], 1.5f);
		check("latencies F6", Main.registerValues[6], 3f);
		check("latencies F10", Main.registerValues[10], 1.25f);
		Main.setDefaults();
	}

	static void badProgram() throws IOException {
		String message = "";
		try {
			run("L.D F6 100\nJUMP F1\n", null);
		} catch (IOException e) {
			message = e.getMessage();
		}
		check("bad program", message.contains("line 2") && message.contains("JUMP"), true);
	}

	// Main.step() cycle by cycle, as the GUI does it, must give the same
	// printout and the same state as Main.start().
	static void steppingEqualsRun() throws IOException {
		String program = "L.D F1 100\nADD.D F2 F1 F1\nMUL.D F3 F2 F1\nS.D F3 200\nL.D F4 200\nSUB.D F5 F4 F2\n";
		run(program, null);
		String expected = String.join("\n", Main.output);
		int cycles = Main.clock;

		load(program, null);
		check("step: nothing done before the first step", Main.cyclesDone(), 0);
		check("step: not finished before the first step", Main.finished, false);
		int steps = 0;
		while (Main.step()) {
			steps++;
			check("step " + steps + ": cycles done", Main.cyclesDone(), steps);
			if (steps == 11) {
				// state in the middle, after cycle 11: ADD.D has just written F2
				check("step 11: ADD.D written", Main.table.get(1).writeBack, 11);
				check("step 11: F2", Main.registerValues[2], 101f);
				check("step 11: F3 waits for M1", Main.registers[3], "M1");
				check("step 11: M1 got its operand", Main.mulInstructions.get(0).Qj, "");
				check("step 11: MUL.D not started", Main.table.get(2).execStart, 0);
				check("step 11: not finished", Main.finished, false);
			}
		}
		check("step: number of steps", steps, cycles);
		check("step: finished", Main.finished, true);
		check("step: output equals run to end", String.join("\n", Main.output), expected);
		check("step: a step after the end does nothing", Main.step(), false);
		check("step: cycles after an extra step", Main.cyclesDone(), cycles);
		check("step: output after an extra step", String.join("\n", Main.output), expected);
	}

	// SUB.D F8 F2 F6 writes 0 to F8. The summary lists registers that were
	// written, not registers that are not 0.
	static void writtenZeroIsShown() throws IOException {
		run("L.D F6 100\nL.D F2 100\nSUB.D F8 F2 F6\nS.D F8 300\n", null);
		String summary = String.join("\n", Main.output);
		summary = summary.substring(summary.indexOf("===== finished"));
		check("zero: F8 in the summary", summary.contains("F8=0.0"), true);
		check("zero: memory 300 in the summary", summary.contains("[300]=0.0"), true);
		check("zero: F9 not in the summary", summary.contains("F9"), false);
	}

	static void emptyAndMissingProgram() {
		String message = "";
		try {
			run("# only a comment\n\n", null);
		} catch (IOException e) {
			message = e.getMessage();
		}
		check("empty program", message.contains("no instructions"), true);

		message = "";
		try {
			Main.reset();
			Hello.readData(new File(dir, "missing.txt").getPath());
		} catch (IOException e) {
			message = e.getMessage();
		}
		check("missing program", message.contains("missing.txt") && message.contains("no such file"), true);
	}

	static void run(String program, String config) throws IOException {
		load(program, config);
		Main.start();
	}

	// Assembles a program without running it.
	static void load(String program, String config) throws IOException {
		File p = new File(dir, "program.txt");
		Files.writeString(p.toPath(), program);
		Main.setDefaults();
		if (config != null) {
			File c = new File(dir, "config.txt");
			Files.writeString(c.toPath(), config);
			Main.loadConfig(c.getPath());
		}
		Main.reset();
		Hello.readData(p.getPath());
	}

	static void table(String name, int[]... expected) {
		check(name + " rows", Main.table.size(), expected.length);
		for (int i = 0; i < expected.length && i < Main.table.size(); i++) {
			Instruction row = Main.table.get(i);
			int[] actual = { row.issue, row.execStart, row.execEnd, row.writeBack };
			check(name + ": " + row.inst + " (issue, exec start, exec end, write)",
					Arrays.toString(actual), Arrays.toString(expected[i]));
		}
	}

	// at the end every station is free and no register waits for one
	static void checkIdle(String name) {
		boolean idle = true;
		for (ReservationObject s : Main.addInstructions)
			idle &= s.busy == 0;
		for (ReservationObject s : Main.mulInstructions)
			idle &= s.busy == 0;
		for (loadReservationObject s : Main.loadInstructions)
			idle &= s.busy == 0;
		for (storeReservationObject s : Main.storeInstructions)
			idle &= s.busy == 0;
		for (String q : Main.registers)
			idle &= q.isEmpty();
		check(name + " idle at the end", idle, true);
	}

	static void check(String name, Object actual, Object expected) {
		if (expected.equals(actual))
			return;
		failures++;
		System.out.println("FAILED " + name);
		System.out.println("  expected: " + expected);
		System.out.println("  actual  : " + actual);
	}
}
