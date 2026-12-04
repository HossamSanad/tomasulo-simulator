import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;

// Assembler. Turns the program text into 32-bit instruction words and
// puts them in Main.memory. The constructor is what the GUI calls: it
// reads config.txt, empties the machine and assembles the program. The
// GUI then runs it cycle by cycle with Main.step().
//
// Word layout:
//   bits 26-31  opcode (0 ADD.D, 1 SUB.D, 2 MUL.D, 3 DIV.D, 4 L.D, 5 S.D)
//   bits 21-25  first register (destination, or the source of S.D)
//   bits 16-20  second register   (ADD.D, SUB.D, MUL.D, DIV.D)
//   bits 11-15  third register    (ADD.D, SUB.D, MUL.D, DIV.D)
//   bits 0-20   memory address    (L.D, S.D)
public class Hello {

	static final String DEFAULT_PROGRAM = "test.txt";
	static final String DEFAULT_CONFIG = "config.txt";

	public Hello() throws IOException {
		this(DEFAULT_PROGRAM);
	}

	public Hello(String fileName) throws IOException {
		// Start from the defaults, so that a key removed from config.txt
		// between two loads goes back to its default.
		Main.setDefaults();
		if (new File(DEFAULT_CONFIG).isFile())
			Main.loadConfig(DEFAULT_CONFIG);
		Main.reset();
		try {
			readData(fileName);
		} catch (IOException e) {
			Main.reset(); // do not leave half a program in the machine
			throw e;
		}
	}

	public static void readData() throws IOException {
		readData(DEFAULT_PROGRAM);
	}

	public static void readData(String fileName) throws IOException {
		if (!new File(fileName).isFile())
			throw new IOException("cannot read the program " + fileName + ": no such file");
		try (BufferedReader br = new BufferedReader(new FileReader(fileName))) {
			String line = br.readLine();
			int lineNumber = 0;

			while (line != null) {
				lineNumber++;
				line = line.trim().replaceAll("\\s+", " ");
				if (line.isEmpty() || line.startsWith("#")) {
					line = br.readLine();
					continue;
				}
				String where = fileName + " line " + lineNumber + ": ";

				int currentValue = 0;
				String x[] = line.split(" ");
				x[0] = x[0].toUpperCase();

				switch (x[0]) {
					case "ADD.D":
					case "SUB.D":
					case "MUL.D":
					case "DIV.D":
						if (x.length != 4)
							throw new IOException(where + x[0] + " needs three registers");
						int opcode = x[0].equals("ADD.D") ? 0 : x[0].equals("SUB.D") ? 1 : x[0].equals("MUL.D") ? 2 : 3;
						currentValue = returnValue(26, 31, currentValue, opcode);
						currentValue = returnValue(21, 25, currentValue, register(x[1], where));
						currentValue = returnValue(16, 20, currentValue, register(x[2], where));
						currentValue = returnValue(11, 15, currentValue, register(x[3], where));
						break;

					case "L.D":
					case "S.D":
						if (x.length != 3)
							throw new IOException(where + x[0] + " needs a register and an address");
						currentValue = returnValue(26, 31, currentValue, x[0].equals("L.D") ? 4 : 5);
						currentValue = returnValue(21, 25, currentValue, register(x[1], where));
						currentValue = returnValue(0, 20, currentValue, address(x[2], where));
						break;

					default:
						throw new IOException(where + "unknown instruction " + x[0]);
				}
				if (Main.numOfInstructions == Main.memory.length)
					throw new IOException(where + "the program is too long");
				Instruction one = new Instruction(currentValue, line, Main.numOfInstructions);
				one.line = lineNumber;
				Main.table.add(one);
				Main.memory[Main.numOfInstructions++] = currentValue;
				line = br.readLine();
			}
		}
		if (Main.numOfInstructions == 0)
			throw new IOException(fileName + ": the program has no instructions");
	}

	private static int register(String text, String where) throws IOException {
		try {
			if (text.toUpperCase().startsWith("F")) {
				int n = Integer.parseInt(text.substring(1));
				if (n >= 0 && n < Main.registers.length)
					return n;
			}
		} catch (NumberFormatException e) {
			// reported below
		}
		throw new IOException(where + "bad register " + text + ", use F0 to F" + (Main.registers.length - 1));
	}

	private static int address(String text, String where) throws IOException {
		try {
			int n = Integer.parseInt(text);
			if (n >= 0 && n < Main.data.length)
				return n;
		} catch (NumberFormatException e) {
			// reported below
		}
		throw new IOException(where + "bad address " + text + ", use 0 to " + (Main.data.length - 1));
	}

	// Puts valueToAdd in bits start..end of currentValue.
	public static int returnValue(int start, int end, int currentValue, int valueToAdd) {
		int j = 0;
		for (int i = 0; i < 32; i++) {
			if (i >= start && i <= end) {
				int bit = valueToAdd & (1 << j);
				if (bit != 0) {
					currentValue = currentValue | (1 << i);
				}
				j++;
			}
		}
		return currentValue;
	}

}
