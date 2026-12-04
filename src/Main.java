import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.IOException;
import java.util.*;

// The simulator. Each cycle does three steps in this order:
//   execute  stations with ready operands run for one cycle
//   write    one finished instruction puts its result on the common data bus
//   fetch    the next instruction is issued if a station of its kind is free
//
// The order matters. Write comes after execute, so a result that reaches the
// bus in cycle n is used by a waiting station from cycle n+1. Issue comes
// last, so an instruction issued in cycle n starts in cycle n+1 at the
// earliest, and it can take a station that was freed by the write of the
// same cycle.
//
// step() runs one cycle. The console (start()) and the GUI (class start)
// both call it, so they show the same simulation.
//
// Console mode:  java -cp out Main [program] [--config file] [--summary]
public class Main {

	// ---- configuration: defaults, a config file can change them (see loadConfig) ----

	// execution time in cycles
	static int addLatency = 4;
	static int subLatency = 4;
	static int mulLatency = 4;
	static int divLatency = 4;
	static int loadLatency = 4;
	static int storeLatency = 4;

	// number of reservation stations and buffers
	static int addStations = 4;
	static int mulStations = 4;
	static int loadBuffers = 4;
	static int storeBuffers = 4;

	// initial data memory and registers, everything else starts at 0
	static TreeMap<Integer, Float> initialMemory = new TreeMap<>();
	static TreeMap<Integer, Float> initialRegisters = new TreeMap<>();

	// ---- state ----

	static LinkedList<String> output = new LinkedList<String>();   // the printout, one line per entry
	static ArrayList<Instruction> toWrite = new ArrayList<>();      // finished, waiting for the bus, first in first out
	static ArrayList<Instruction> table = new ArrayList<>();        // the timing table, one row per instruction

	static int executedInst = 0;                 // instructions that have written back

	static int[] memory = new int[1024];         // instruction memory
	static float[] data = new float[1024];       // data memory
	static int numOfInstructions = 0;

	static ArrayList<ReservationObject> addInstructions = new ArrayList<>();
	static ArrayList<ReservationObject> mulInstructions = new ArrayList<>();
	static ArrayList<loadReservationObject> loadInstructions = new ArrayList<>();
	static ArrayList<storeReservationObject> storeInstructions = new ArrayList<>();

	// The cycle that the next step() simulates. After the last cycle it
	// stays at that cycle, so at the end it is the total number of cycles.
	static int clock = 1;
	static boolean finished = false;             // every instruction has written back
	static String[] registers = new String[32];          // register status: the station that will write the register, "" if none
	static float[] registerValues = new float[32];
	static int pc = 0;

	static ArrayList<String> events = new ArrayList<>(); // what happened in the current cycle

	// Registers and memory cells the configuration or the program wrote, and
	// memory cells a load read. The printout and the GUI show these and not
	// only the cells that are not 0: SUB.D F8 F2 F2 writes a 0 that should
	// be visible.
	static boolean[] registerTouched = new boolean[32];
	static TreeSet<Integer> touchedMemory = new TreeSet<>();

	static {
		setDefaults();
		reset();
	}

	// The values the project was written with. Address 100 holds 50.5 so
	// that the loads in test.txt and in the report's test cases read something.
	public static void setDefaults() {
		addLatency = subLatency = mulLatency = divLatency = loadLatency = storeLatency = 4;
		addStations = mulStations = loadBuffers = storeBuffers = 4;
		initialMemory.clear();
		initialMemory.put(100, 50.5f);
		initialRegisters.clear();
	}

	// Reads "key = value" lines. Keys:
	//   latency.add, latency.sub, latency.mul, latency.div, latency.load, latency.store
	//   stations.add, stations.mul, buffers.load, buffers.store
	//   memory.<address>      initial value of a data memory cell
	//   register.F<number>    initial value of a register
	// Lines that start with # are comments. Call reset() afterwards.
	public static void loadConfig(String fileName) throws IOException {
		if (!new File(fileName).isFile())
			throw new IOException("cannot read the configuration " + fileName + ": no such file");
		try (BufferedReader br = new BufferedReader(new FileReader(fileName))) {
			String line;
			int lineNumber = 0;
			while ((line = br.readLine()) != null) {
				lineNumber++;
				line = line.trim();
				if (line.isEmpty() || line.startsWith("#"))
					continue;
				String where = fileName + " line " + lineNumber + ": ";
				String[] parts = line.split("=");
				if (parts.length != 2)
					throw new IOException(where + "expected key = value");
				String key = parts[0].trim().toLowerCase();
				String value = parts[1].trim();
				try {
					if (key.startsWith("memory.")) {
						int address = Integer.parseInt(key.substring(7));
						if (address < 0 || address >= data.length)
							throw new IOException(where + "address must be 0 to " + (data.length - 1));
						initialMemory.put(address, Float.parseFloat(value));
						continue;
					}
					if (key.startsWith("register.f")) {
						int r = Integer.parseInt(key.substring(10));
						if (r < 0 || r >= registers.length)
							throw new IOException(where + "register must be F0 to F" + (registers.length - 1));
						initialRegisters.put(r, Float.parseFloat(value));
						continue;
					}
					int n = Integer.parseInt(value);
					if (n < 1)
						throw new IOException(where + "the value must be at least 1");
					switch (key) {
						case "latency.add": addLatency = n; break;
						case "latency.sub": subLatency = n; break;
						case "latency.mul": mulLatency = n; break;
						case "latency.div": divLatency = n; break;
						case "latency.load": loadLatency = n; break;
						case "latency.store": storeLatency = n; break;
						case "stations.add": addStations = n; break;
						case "stations.mul": mulStations = n; break;
						case "buffers.load": loadBuffers = n; break;
						case "buffers.store": storeBuffers = n; break;
						default: throw new IOException(where + "unknown key " + key);
					}
				} catch (NumberFormatException e) {
					throw new IOException(where + "bad number");
				}
			}
		}
	}

	// Empties the machine and builds the stations from the configuration.
	public static void reset() {
		output.clear();
		toWrite.clear();
		table.clear();
		events.clear();
		executedInst = 0;
		numOfInstructions = 0;
		clock = 1;
		finished = false;
		pc = 0;
		Arrays.fill(registerTouched, false);
		touchedMemory.clear();
		Arrays.fill(memory, 0);
		Arrays.fill(data, 0);
		Arrays.fill(registers, "");
		Arrays.fill(registerValues, 0);
		for (Map.Entry<Integer, Float> e : initialMemory.entrySet()) {
			data[e.getKey()] = e.getValue();
			touchedMemory.add(e.getKey());
		}
		for (Map.Entry<Integer, Float> e : initialRegisters.entrySet()) {
			registerValues[e.getKey()] = e.getValue();
			registerTouched[e.getKey()] = true;
		}

		addInstructions = new ArrayList<>();
		for (int i = 1; i <= addStations; i++)
			addInstructions.add(new ReservationObject("A" + i));
		mulInstructions = new ArrayList<>();
		for (int i = 1; i <= mulStations; i++)
			mulInstructions.add(new ReservationObject("M" + i));
		loadInstructions = new ArrayList<>();
		for (int i = 1; i <= loadBuffers; i++)
			loadInstructions.add(new loadReservationObject("L" + i));
		storeInstructions = new ArrayList<>();
		for (int i = 1; i <= storeBuffers; i++)
			storeInstructions.add(new storeReservationObject("S" + i));
	}

	// Issue: put the next instruction in a free station of its kind.
	// If there is none the instruction waits and is tried again next cycle.
	public static void fetch() {
		if(pc >= numOfInstructions)
		{
			return;
		}
		Instruction current = table.get(pc);

		boolean fetch = false;
		int opCode = getBits(26,31, current);

		if(opCode <= 3)
		{
			ArrayList<ReservationObject> stations = opCode <= 1 ? addInstructions : mulInstructions;
			ReservationObject free = null;
			for(ReservationObject s : stations)
			{
				if(s.busy == 0 && free == null)
					free = s;
			}
			if(free != null)
			{
				fetch = true;
				int r1 = getBits(21, 25, current); // dest
				int r2 = getBits(16, 20, current); // source1
				int r3 = getBits(11, 15, current); // source2

				free.busy = 1;
				free.myInstruction = current;
				if(opCode == 0)
				{
					free.op = "add";
					free.remTime = addLatency;
				}
				else if(opCode == 1)
				{
					free.op = "sub";
					free.remTime = subLatency;
				}
				else if(opCode == 2)
				{
					free.op = "mul";
					free.remTime = mulLatency;
				}
				else
				{
					free.op = "div";
					free.remTime = divLatency;
				}

				// An operand is taken from the register file if it is there,
				// otherwise the station remembers who will produce it.
				if(registers[r2].isEmpty())
					free.vj = registerValues[r2];
				else
					free.Qj = registers[r2];

				if(registers[r3].isEmpty())
					free.vk = registerValues[r3];
				else
					free.Qk = registers[r3];

				// after the operands, so that ADD.D F1 F1 F2 reads the old F1
				registers[r1] = free.name;
				current.name = free.name;
			}
		}

		else if(opCode == 4)
		{
			loadReservationObject free = null;
			for(loadReservationObject s : loadInstructions)
			{
				if(s.busy == 0 && free == null)
					free = s;
			}
			if(free != null)
			{
				fetch = true;
				free.busy = 1;
				free.myInstruction = current;
				free.address = getBits(0, 20, current);
				free.remTime = loadLatency;

				int r1 = getBits(21, 25, current);
				registers[r1] = free.name;
				current.name = free.name;
			}
		}

		else if(opCode == 5)
		{
			storeReservationObject free = null;
			for(storeReservationObject s : storeInstructions)
			{
				if(s.busy == 0 && free == null)
					free = s;
			}
			if(free != null)
			{
				fetch = true;
				free.busy = 1;
				free.myInstruction = current;
				free.address = getBits(0, 20, current);
				free.remTime = storeLatency;

				int r1 = getBits(21, 25, current);
				if(registers[r1].isEmpty())
					free.v = registerValues[r1];
				else
					free.q = registers[r1];
				current.name = free.name;
			}
		}

		if(fetch) {
			current.issue = clock;
			events.add("issue: " + current.inst + " -> " + current.name);
			pc++;
		}
		else
		{
			events.add("issue: " + current.inst + " waits for a free station");
		}
	}

	// Execute: every station that has its operands runs for one cycle.
	// A station that finished in an earlier cycle joins the queue for the bus.
	public static void execute() {

		// Finished instructions queue up, earlier in the program first if
		// several finished in the same cycle.
		ArrayList<Instruction> finished = new ArrayList<>();

		for(ReservationObject current : addInstructions)
			executeStation(current, finished);

		for(ReservationObject current : mulInstructions)
			executeStation(current, finished);

		for(loadReservationObject current : loadInstructions)
		{
			if(current.busy == 0)
				continue;
			if(current.remTime == 0)
			{
				if(!toWrite.contains(current.myInstruction))
					finished.add(current.myInstruction);
				continue;
			}
			// a load waits for earlier stores to the same address
			if(current.myInstruction.execStart == 0 && earlierStore(current.address, current.myInstruction.id))
				continue;
			tick(current.myInstruction);
			current.remTime = current.remTime - 1;
			if(current.remTime == 0)
			{
				current.myInstruction.tempResult = data[current.address];
				touchedMemory.add(current.address);
				done(current.myInstruction);
			}
		}

		for(storeReservationObject current : storeInstructions)
		{
			if(current.busy == 0)
				continue;
			if(current.remTime == 0)
			{
				if(!toWrite.contains(current.myInstruction))
					finished.add(current.myInstruction);
				continue;
			}
			if(!Objects.equals(current.q, ""))
				continue;
			// a store waits for earlier loads and stores of the same address
			if(current.myInstruction.execStart == 0
					&& (earlierStore(current.address, current.myInstruction.id) || earlierLoad(current.address, current.myInstruction.id)))
				continue;
			tick(current.myInstruction);
			current.remTime = current.remTime - 1;
			current.myInstruction.tempResult = current.v;
			if(current.remTime == 0)
				done(current.myInstruction);
		}

		// Stations are visited list by list. Sorting by program position
		// makes the order on the bus independent of the kind of station.
		finished.sort(Comparator.comparingInt(i -> i.id));
		toWrite.addAll(finished);
	}

	private static void executeStation(ReservationObject current, ArrayList<Instruction> finished) {
		if(current.busy == 0)
			return;
		if(current.remTime == 0)
		{
			if(!toWrite.contains(current.myInstruction))
				finished.add(current.myInstruction);
			return;
		}
		if(Objects.equals(current.Qj, "") && Objects.equals(current.Qk, ""))
		{
			tick(current.myInstruction);
			current.remTime = current.remTime - 1;
			if(Objects.equals(current.op, "add"))
				current.myInstruction.tempResult = current.vj + current.vk;
			if(Objects.equals(current.op, "sub"))
				current.myInstruction.tempResult = current.vj - current.vk;
			if(Objects.equals(current.op, "mul"))
				current.myInstruction.tempResult = current.vj * current.vk;
			if(Objects.equals(current.op, "div"))
				current.myInstruction.tempResult = current.vj / current.vk;
			if(current.remTime == 0)
				done(current.myInstruction);
		}
	}

	// notes the first cycle of execution in the timing table
	private static void tick(Instruction i) {
		if(i.execStart == 0)
		{
			i.execStart = clock;
			events.add("execute: " + i.inst + " starts in " + i.name);
		}
	}

	// notes the last cycle of execution in the timing table
	private static void done(Instruction i) {
		i.execEnd = clock;
		events.add("execute: " + i.inst + " finishes in " + i.name);
	}

	// The two checks below keep loads and stores of one address in program
	// order. The addresses are absolute, so they are known at issue and a
	// comparison of the buffers is enough. A buffer is busy until its write,
	// so "still in a buffer" means "has not read or written memory yet".
	static boolean earlierStore(int address, int id) {
		for(storeReservationObject s : storeInstructions)
			if(s.busy == 1 && s.address == address && s.myInstruction.id < id)
				return true;
		return false;
	}

	static boolean earlierLoad(int address, int id) {
		for(loadReservationObject l : loadInstructions)
			if(l.busy == 1 && l.address == address && l.myInstruction.id < id)
				return true;
		return false;
	}

	// Write: the first instruction in the queue broadcasts its result to the
	// registers and stations that wait for it, and its station becomes free.
	// One result per cycle. A store has no result to broadcast, it writes
	// memory and does not take the bus.
	public static void write()
	{
		Iterator<Instruction> it = toWrite.iterator();
		while(it.hasNext())
		{
			Instruction first = it.next();
			if(first.name.charAt(0) != 'S')
				continue;
			it.remove();
			for(storeReservationObject current : storeInstructions)
			{
				if(current.name.equals(first.name))
				{
					data[current.address] = first.tempResult;
					touchedMemory.add(current.address);
					events.add("write: " + first.inst + " stores " + first.tempResult + " at address " + current.address);
					current.clear();
				}
			}
			first.writeBack = clock;
			executedInst++;
		}

		if(toWrite.size() >= 1)
		{
			executedInst++;
			Instruction first = toWrite.remove(0);

			String name = first.name;
			float result = first.tempResult;
			first.writeBack = clock;
			events.add("write: " + first.inst + " puts " + name + " = " + result + " on the bus");

			// Only a register that still waits for this station takes the
			// value. If a later instruction renamed the register, the tag
			// is different and the result goes to the waiting stations only.
			for(int i = 0; i < registers.length; i++)
			{
				if(registers[i].equals(name))
				{
					registers[i] = "";
					registerValues[i] = result;
					registerTouched[i] = true;
				}
			}

			for(ReservationObject current : addInstructions)
				wakeUp(current, name, result);

			for(ReservationObject current : mulInstructions)
				wakeUp(current, name, result);

			for(storeReservationObject current : storeInstructions)
			{
				if(current.busy == 1 && current.q.equals(name))
				{
					current.q = "";
					current.v = result;
				}
			}

			// the station is free again
			for(ReservationObject current : addInstructions)
				if(current.name.equals(name))
					current.clear();
			for(ReservationObject current : mulInstructions)
				if(current.name.equals(name))
					current.clear();
			for(loadReservationObject current : loadInstructions)
				if(current.name.equals(name))
					current.clear();
		}
	}

	private static void wakeUp(ReservationObject current, String name, float result) {
		if(current.busy == 0)
			return;
		if(current.Qj.equals(name))
		{
			current.Qj = "";
			current.vj = result;
		}
		if(current.Qk.equals(name))
		{
			current.Qk = "";
			current.vk = result;
		}
	}

	// Runs one clock cycle and adds its state to the output.
	// Returns false if there was nothing left to do.
	public static boolean step()
	{
		if(finished)
			return false;
		if(numOfInstructions == 0)
		{
			// nothing to simulate: 0 cycles
			clock = 0;
			finished = true;
			summary();
			return false;
		}
		// Every instruction writes back at the latest one cycle after its
		// operands are ready and its execution is over, so a correct run is
		// far below this limit. It turns a bug into an error, not a hang.
		if(clock > 1000000)
			throw new IllegalStateException("no progress after " + clock + " cycles");
		events.clear();
		execute();
		write();
		fetch();
		out();
		if(executedInst < numOfInstructions)
			clock++;
		else
		{
			finished = true;
			summary();
		}
		return true;
	}

	// Number of cycles simulated so far.
	public static int cyclesDone()
	{
		return finished ? clock : clock - 1;
	}

	// Runs the program to the end.
	public static void start()
	{
		while (step())
			;
	}

	// Adds the state after the current cycle to the output.
	public static void out() {
		output.add("===== cycle " + clock + " =====");
		for(String e : events)
			output.add("  " + e);
		outTable();

		output.add("Add/sub stations:");
		output.add("  Name  Busy Op   Vj         Vk         Qj   Qk   Time left");
		for(ReservationObject s : addInstructions)
			output.add("  " + s);
		output.add("Mul/div stations:");
		output.add("  Name  Busy Op   Vj         Vk         Qj   Qk   Time left");
		for(ReservationObject s : mulInstructions)
			output.add("  " + s);
		output.add("Load buffers:");
		output.add("  Name  Busy Address Time left");
		for(loadReservationObject s : loadInstructions)
			output.add("  " + s);
		output.add("Store buffers:");
		output.add("  Name  Busy Address V          Q    Time left");
		for(storeReservationObject s : storeInstructions)
			output.add("  " + s);

		output.add("Register status (registers that were never written are left out):");
		output.add("  " + registerLine());
		output.add("");
	}

	private static void outTable() {
		output.add("Instruction timing:");
		output.add("  Instruction            Issue  Exec start  Exec end  Write");
		for(Instruction i : table)
			output.add("  " + String.format("%-20s %7s %11s %9s %6s", i.inst, cycle(i.issue), cycle(i.execStart),
					cycle(i.execEnd), cycle(i.writeBack)).stripTrailing());
	}

	private static String cycle(int c) {
		return c == 0 ? "" : c + "";
	}

	// "F2=50.5 F9<-M1": a value, or the station the register waits for
	private static String registerLine() {
		StringBuilder sb = new StringBuilder();
		for(int i = 0; i < registers.length; i++)
		{
			if(!registers[i].isEmpty())
				sb.append("F").append(i).append("<-").append(registers[i]).append("  ");
			else if(registerTouched[i])
				sb.append("F").append(i).append("=").append(registerValues[i]).append("  ");
		}
		return sb.length() == 0 ? "(none written)" : sb.toString().trim();
	}

	// Adds the final table, registers and memory to the output.
	public static void summary() {
		output.add("===== finished in " + clock + " cycles =====");
		outTable();
		output.add("Registers: " + registerLine());
		StringBuilder sb = new StringBuilder();
		for(int i : touchedMemory)
			sb.append("[").append(i).append("]=").append(data[i]).append("  ");
		output.add("Memory:    " + (sb.length() == 0 ? "(none used)" : sb.toString().trim()));
	}

	static final String USAGE = "usage: java -cp out Main [program] [--config file] [--summary]\n"
			+ "  program         program file, default test.txt\n"
			+ "  --config file   configuration file, default config.txt if it exists\n"
			+ "  --summary       print only the final timing table, registers and memory\n"
			+ "The GUI is started with: java -cp out start [program]";

	public static void main(String[] args) {
		String program = null;
		String config = null;
		boolean summaryOnly = false;
		for(int i = 0; i < args.length; i++)
		{
			if(args[i].equals("--console"))
				continue; // console is the only mode of this class
			else if(args[i].equals("--help") || args[i].equals("-h"))
			{
				System.out.println(USAGE);
				return;
			}
			else if(args[i].equals("--summary"))
				summaryOnly = true;
			else if(args[i].equals("--config") && i + 1 < args.length)
				config = args[++i];
			else if(!args[i].startsWith("--") && program == null)
				program = args[i];
			else
			{
				System.err.println(USAGE);
				System.exit(1);
			}
		}
		if(program == null)
			program = Hello.DEFAULT_PROGRAM;
		if(config == null && new File(Hello.DEFAULT_CONFIG).isFile())
			config = Hello.DEFAULT_CONFIG;

		try {
			if(config != null)
				loadConfig(config);
			reset();
			Hello.readData(program);
		} catch (IOException e) {
			System.err.println(e.getMessage());
			System.exit(1);
		}
		start();

		boolean show = !summaryOnly;
		for(String line : output)
		{
			if(line.startsWith("===== finished"))
				show = true;
			if(show)
				System.out.println(line);
		}
	}

	// Bits start..end of the instruction word.
	public static int getBits(int start, int end, Instruction myInstruction) {
		int j = 0;
		int result = 0;
		for (int i = 0; i < 32; i++) {
			int bit = myInstruction.value & (1 << i);
			if (i >= start && i <= end) {
				if (bit != 0) {
					result = result | (1 << j);
				}
				j++;
			}
		}

		return result;
	}

}
