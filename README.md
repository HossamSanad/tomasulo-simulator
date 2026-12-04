# Tomasulo Algorithm Simulator

A cycle-by-cycle simulator of Tomasulo's algorithm for out-of-order execution, written in Java with a Swing interface and a console mode.
Project for the Microprocessors course at the German University in Cairo, Winter 2022.

![The window after cycle 13 of examples/chain.txt](docs/gui-cycle-13.png)

## What it does

- Parses a floating-point assembly program: `ADD.D`, `SUB.D`, `MUL.D`, `DIV.D`, `L.D`, `S.D`
- Issues instructions into add/sub and mul/div reservation stations and load and store buffers
- Tracks operand readiness through register tags (`Vj`, `Vk`, `Qj`, `Qk`)
- Executes with per-operation latencies, then writes results back in FIFO order on the common data bus
- Shows the reservation stations, buffers, register status, memory and the instruction timing table after each cycle, in a window or as text

## Architecture

![Modelled hardware: instruction queue, FP register file with register status, load and store buffers, add/sub and mul/div reservation stations, data memory, FP adder and multiplier, common data bus](docs/architecture.drawio.svg)

## Run

Java 17 or newer. No other dependencies.

```bash
javac -d out src/*.java
java -cp out start            # GUI
java -cp out Main             # console
```

Both read the program from `test.txt` in the working directory. A different file can be given as an argument: `java -cp out start examples/chain.txt` or `java -cp out Main examples/chain.txt`.

### GUI

One window. The buttons:

| Button | What it does |
| --- | --- |
| Open program... | file chooser, loads another program |
| Step | runs one clock cycle. Enter does the same |
| Run to end | runs until every instruction has written its result |
| Reset | reads the program and `config.txt` again and goes back to cycle 0 |
| Text trace | opens a second window with the cycles so far as text, the same text the console mode prints |

The window shows the program, the events of the last cycle, the instruction timing table, the add/sub and mul/div stations, the load and store buffers, the register status and the memory cells that were read or written. Cells that changed in the last cycle are yellow. In the program view `>` marks the instruction that is issued next. The State column of the timing table says what each instruction is waiting for.

Cycle 5 of `examples/chain.txt`. All four load buffers are busy, the fifth load waits:

![Cycle 5: the fifth load waits for a free buffer](docs/gui-cycle-5.png)

The end of the same run:

![The finished run](docs/gui-finished.png)

A program with an error is not loaded. A dialog shows the file, the line and the reason, and the program that was loaded before stays.

### Console

```bash
java -cp out Main [program] [--config file] [--summary]
```

`--summary` prints only the final timing table, registers and memory. `--config` names a configuration file other than `config.txt`. `--help` prints the options.

Errors name the file, the line and the reason:

```
$ java -cp out Main bad.txt
bad.txt line 1: ADD.D needs three registers
$ java -cp out Main nofile.txt
cannot read the program nofile.txt: no such file
```

## Instruction set

| Instruction | Meaning |
| --- | --- |
| `ADD.D Fd Fs Ft` | `Fd = Fs + Ft` |
| `SUB.D Fd Fs Ft` | `Fd = Fs - Ft` |
| `MUL.D Fd Fs Ft` | `Fd = Fs * Ft` |
| `DIV.D Fd Fs Ft` | `Fd = Fs / Ft` |
| `L.D Fd address` | `Fd = memory[address]` |
| `S.D Fs address` | `memory[address] = Fs` |

Registers are `F0` to `F31`. Addresses are 0 to 1023 and absolute, there is no base register. One instruction per line, blank lines and lines starting with `#` are skipped. A file without instructions is an error.

The values are Java `float`. A division by zero gives `Infinity` or `NaN`, it does not stop the run.

The default program in `test.txt`:

```
L.D F6 100
L.D F2 100
MUL.D F9 F2 F6
SUB.D F8 F2 F6
S.D F9 150
```

`examples/chain.txt` is a second program. It has five loads for four load buffers and a store followed by a load of the same address.

## Configuration

`config.txt` in the working directory is read if it exists. The GUI shows the latencies in use in its bottom line. The file in this repository holds the default values, so deleting it changes nothing.

| Key | Default | Meaning |
| --- | --- | --- |
| `latency.add`, `latency.sub`, `latency.mul`, `latency.div`, `latency.load`, `latency.store` | 4 | execution time in cycles |
| `stations.add`, `stations.mul` | 4 | number of add/sub and mul/div reservation stations |
| `buffers.load`, `buffers.store` | 4 | number of load and store buffers |
| `memory.<address>` | `memory.100 = 50.5` | initial value of a data memory cell |
| `register.F<n>` | none | initial value of a register |

Registers and memory start at 0, except memory address 100, which starts at 50.5. That value comes from the original project, where it was set in code so that the loads in the test programs read something. The same defaults are in `Main.setDefaults()`.

## Rules of the simulation

Each cycle does three steps in this order: execute, write, issue.

- **Issue.** One instruction per cycle, in program order. It needs a free station or buffer of its kind, otherwise it waits. An operand is copied from the register file if it is there, otherwise the station keeps the name of the station that will produce it.
- **Execute.** A station starts when both operands are ready. An instruction issued in cycle n starts in cycle n+1 at the earliest. An operand that is on the bus in cycle n can be used from cycle n+1.
- **Write.** An instruction writes in a cycle after its last execution cycle. Only one result is on the common data bus per cycle. Waiting instructions go first in, first out. If two finish in the same cycle, the one earlier in the program goes first. The write frees the station, and an instruction can be issued into it in the same cycle.
- **Stores** wait for their value, execute, then write memory in the next cycle. They do not use the bus.
- **Memory order.** A load does not start while an earlier store to the same address is still in a store buffer. A store does not start while an earlier load or store of the same address is still in a buffer.

## Output

The console prints one block per cycle: the events of the cycle, then the state after it. The state after cycle 7 of the default program. Both loads are done, `MUL.D` and `SUB.D` have their operands and start in cycle 8, the store waits for `M1`:

```
===== cycle 7 =====
  write: L.D F2 100 puts L2 = 50.5 on the bus
Instruction timing:
  Instruction            Issue  Exec start  Exec end  Write
  L.D F6 100                 1           2         5      6
  L.D F2 100                 2           3         6      7
  MUL.D F9 F2 F6             3
  SUB.D F8 F2 F6             4
  S.D F9 150                 5
Add/sub stations:
  Name  Busy Op   Vj         Vk         Qj   Qk   Time left
  A1    1    sub  50.5       50.5       -    -    4
  A2    0
  A3    0
  A4    0
Mul/div stations:
  Name  Busy Op   Vj         Vk         Qj   Qk   Time left
  M1    1    mul  50.5       50.5       -    -    4
  M2    0
  M3    0
  M4    0
Load buffers:
  Name  Busy Address Time left
  L1    0
  L2    0
  L3    0
  L4    0
Store buffers:
  Name  Busy Address V          Q    Time left
  S1    1    150     -          M1   4
  S2    0
  S3    0
  S4    0
Register status (registers that were never written are left out):
  F2=50.5  F6=50.5  F8<-A1  F9<-M1
```

The events are `issue`, `execute: ... starts`, `execute: ... finishes` and `write`. The end of the same run, which is all that `--summary` prints:

```
===== finished in 17 cycles =====
Instruction timing:
  Instruction            Issue  Exec start  Exec end  Write
  L.D F6 100                 1           2         5      6
  L.D F2 100                 2           3         6      7
  MUL.D F9 F2 F6             3           8        11     12
  SUB.D F8 F2 F6             4           8        11     13
  S.D F9 150                 5          13        16     17
Registers: F2=50.5  F6=50.5  F8=0.0  F9=2550.25
Memory:    [100]=50.5  [150]=2550.25
```

`F8` is listed although it is 0, because `SUB.D` wrote it. Registers and memory cells that were never written or read are left out.

## Tests

```bash
javac -d out src/*.java test/*.java
java -cp out TomasuloTest
```

`TomasuloTest` checks the timing table, registers and memory for the default program, `examples/chain.txt`, the three test cases of the report, a dependency chain through a store and a load, a program that runs out of load buffers, and the textbook example with other latencies. The expected values were worked out by hand. It also checks that stepping one cycle at a time gives the same printout and state as a run to the end, that a register written with 0 is in the summary, and the error messages for a bad, an empty and a missing program. It prints `all checks passed` or the failed checks.

The GUI has no automatic test. It reads its tables from the same state that the tests check.

## Layout

| File | Purpose |
| --- | --- |
| `src/start.java` | GUI entry point and the main window |
| `src/Hello.java` | assembler: program text to instruction words |
| `src/Main.java` | the simulator (`step()` runs one cycle) and the console entry point |
| `src/ReservationObject.java`, `src/loadReservationObject.java`, `src/storeReservationObject.java` | stations and buffers |
| `src/Instruction.java` | a row of the timing table |
| `src/end.java`, `src/MyFrame.java` | text trace window, base window |
| `test/TomasuloTest.java` | tests |
| `test.txt`, `examples/chain.txt` | programs |
| `config.txt` | configuration with the default values |
| `CHANGELOG.md` | what was changed in 2026 |
| `docs/report.md` | the original project report, transcribed |

The design notes and the three test cases of the original report are in [docs/report.md](docs/report.md), transcribed from the report of January 2023. The timings of its test cases are the same now.

The class names of the original were kept: `Hello` is the assembler, `start` the main window and `end` the text trace window.

## History

The simulator was written as coursework in Winter 2022: the classes, the assembler with its instruction encoding, the execute, write, issue loop, the stations and buffers and the Swing windows are from then.
In 2026 it was completed before publishing: stations became fixed slots that stay busy until their result is written, loads and stores of the same address keep their order, and the console mode, `config.txt`, the tests and the stepping GUI were added.
[CHANGELOG.md](CHANGELOG.md) has the full list.
