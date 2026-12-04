# Changelog

The simulator is coursework from Winter 2022. This file lists what was changed on top of it.

## 2026-12-04

GUI

- One main window in place of the start window with one button. It has the program view, the buttons Open program, Step, Run to end, Reset and Text trace, and a cycle counter.
- Tables for the instruction timing, add/sub stations, mul/div stations, load buffers, store buffers, register status and the memory cells in use. They are updated after each cycle. Cells that changed in the last cycle are yellow.
- A State column in the timing table: not issued, waits for a free station, waits for operands, waits for a store, waits for memory order, starts next cycle, executing, waits for the bus, writes next cycle, done.
- The instruction that is issued next is marked in the program view. The events of the last cycle are listed.
- A file chooser to load a program. A program with an error is reported in a dialog and the program loaded before stays.
- System look and feel, fixed window size of 1280 x 800 in place of a maximised window.
- The old output window (`end`) is kept as the text trace window. Closing it no longer ends the program.

Simulator

- `Main.step()` runs one cycle, `Main.cyclesDone()` and `Main.finished` report the progress. `Main.start()` now calls `step()` in a loop, so console and GUI run the same code.
- `Hello(fileName)` only reads `config.txt` and assembles the program. It no longer runs the simulation and opens a window. It starts from the default configuration on every load.
- The summary and the register status list the registers and memory cells that were written or read. This includes cells with the value 0, such as the result of `SUB.D F8 F2 F2`.
- New event line when an instruction finishes executing.
- The timing table has a heading and is indented like the other tables.
- A program file without instructions is an error.
- A missing program or configuration file gives "cannot read the program x: no such file" in place of the Java message.
- `--help` prints the options.
- `Instruction.line` holds the line number in the program file.

Tests and documentation

- New tests: stepping equals a run to the end, the state in the middle of a run, a step after the end, a register written with 0, the empty and the missing program, `examples/chain.txt`. The test removes its temporary files.
- `examples/chain.txt` added.
- Comments on the order of the three steps in a cycle, the memory order checks, the bus order and the cycle limit.
- README: GUI section with screenshots, new output samples, this changelog.

## 2026, before publishing

- Stations are fixed slots with fixed names.
- An instruction that waits for a free station keeps its row in the timing table.
- Registers start at 0, so a program can read a register before anything has written it.
- Loads and stores of the same address keep their program order.
- A station stays busy until its result is written.
- Stores no longer take a turn on the bus. If two instructions finish in the same cycle, the one earlier in the program writes first. The default program takes 17 cycles.
- Added: the console mode with `--summary` and `--config`, `config.txt` for latencies, station counts and initial values, error messages with file and line for bad programs, `TomasuloTest`.
- The output was reformatted. Debug output and unused classes were removed.
