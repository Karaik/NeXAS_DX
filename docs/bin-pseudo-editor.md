# BIN Pseudo Editor

**v1.5.0** · [Workspace](workspace.md) · [Hell Script](workspace.md#hell-script) · [SFW mode](sfw.md) · [Stage Studio](stage-studio.md)

Use **Pseudo** to edit calls and expressions in an existing BSDX script. Switch to **ASM** to inspect or edit individual instructions. **Compile Back** writes a binary file. Choose where to open the script based on which file you want to change.

| Open the script | Where **Compile Back** writes |
| --- | --- |
| In **Hell Script**, select a stage. | The stage script in `mod/`. The editor reads a matching override first and falls back to the root file. Opening a script creates no override. |
| In **Workspace**, select **BALDR SKY DIVEX**, right-click a binary `.bin` and choose **Open as pseudo code**. | The file you selected, even if it is in the root folder. The **Output** folder has no effect on this command. **Work on a copy.** |

For **Hell Script**, open an unpacked folder with `HellConfig.dat`, `Hell.bin` and the stage scripts at the top level. **Save Metadata** writes `mod/HellConfig.dat` separately. After reviewing the overrides, use **Package Update4.pac** to build `mod/pac/Update4.pac`.

[Stage Studio](stage-studio.md) has its own **High-level** and **Low-level** script views. There, **Ctrl+Enter** applies a draft to the stage project. The BIN editor below works directly with files.

## Editing a script

![BIN editor with numbered callouts for the file, view switch, search, code, file actions and status bar](../docimages/readme/guide/bin-editor.webp)

| No. | Control | How to use it |
| --- | --- | --- |
| **1** | File name | Check the script and its current source. In Hell Script, `[ROOT]` marks the original and `[MOD]` marks the override. An asterisk means you have unsaved edits. |
| **2** | Pseudo / ASM | Switch between the two representations of the same compiled script. Each view remembers its query, selection and scroll position when you switch without editing. |
| **3** | Search and arrows | Enter literal text. Search ignores case, counts non-overlapping matches and wraps at both ends. **←** selects the previous match and **→** selects the next. `2 / 5` means the second of five matches. |
| **4** | Code and selected function | Edit directly. In **Pseudo**, select a documented function name such as `LoadMek` to see its signature, call ID and argument notes. |
| **5** | Reload / Compile Back | **Reload** reads the current source again. **Compile Back** checks your edits, writes the target and displays the compiled script. In Hell Script, reloading an existing override keeps you on the MOD layer. |
| **6** | Status and encoding | Look here for unsaved changes, compile results, line and column numbers, and the active encoding. BSDX defaults to `windows-31j` (Windows Japanese). |

### Keyboard shortcuts

Keep focus inside the BIN editor for the script commands.

| Key | Action |
| --- | --- |
| **Ctrl+F** | Focus search. A single-line selection becomes the query. |
| **F3** / **Shift+F3** | Find the next / previous match. |
| **Enter** / **Shift+Enter** | Find the next / previous match while the search field has focus. |
| **Esc** | Return from search to the code pane. |
| **Ctrl+S** | Compile Back. |
| **Ctrl+R** | Reload the script. |
| **Ctrl+W** | Close the standalone BIN window. |
| **F7** | Switch between light and dark themes. |

### Unsaved changes and recovery

Switching in either direction, requesting a reload or closing the editor prompts you when the script has changed. **Compile Back** saves before continuing. **Discard** continues without saving. **Cancel** returns to the draft. Undoing your edits back to the loaded text clears the asterisk.

The [document writer](../src/main/java/com/giga/nexas/controller/BinEditorDocument.java) compiles the draft before requesting a writable path. It writes a temporary BIN beside the target, parses it again and compares the instruction count, opcodes, operands, strings and both property lists with the compiled model. It then replaces the target, using an atomic move where the file system supports it.

- If compilation or verification fails, the draft stays open. Check the reported line and whether the active encoding can represent the text. A failed reload also leaves your draft in place.
- If the message says **Saved the BIN script, but could not refresh the workspace**, the file has already been written. Check the target before retrying.
- The editor checks the original bytes again before replacing a file. If another window has changed or deleted the source, the editor keeps your draft open. Copy the text before using **Reload**. The editor does not lock external programs or make a backup.

## Example · Change one unit in Hell801

Use an unmodified copy of `Hell801：悪夢_03.bin`. This example changes unit ID `0` to `25` for one deployment. The script loads the unit, deploys it and later releases its resources. All three references need the same ID.

1. Open the copy from **Workspace**, or select the stage using that file in **Hell Script**. Confirm the name at **1**. The screenshot illustrates the controls. Use the sample file name to identify this exercise.
2. In **Pseudo**, press **Ctrl+F** and find each fragment below. Change only the indicated number in the first matching call. Keep the remaining arguments intact.

| Find | Change to | Purpose |
| --- | --- | --- |
| `LoadMek(0, 127` | `LoadMek(25, 127` | Load resources for unit 25. |
| `EraseMek(0, 127` | `EraseMek(25, 127` | Release the same resources. |
| `InitDeployMek(1, 2, 0, 10` | `InitDeployMek(1, 2, 25, 10` | Keep slot 1, team 2 and level 10. Change the third argument, the unit ID. |

3. Press **Ctrl+S**. Check **6** for **Compiled and verified** and confirm the three edited calls. In Hell Script the file label should now show `[MOD]`.
4. Switch to **ASM**. In the stock sample, instructions `0002`, `0066` and `0177` now each read `VAL 25`. These are instruction indices, distinct from the line numbers in the status bar.

Changing the script leaves the stage metadata untouched. If the selection menu should list the new enemy, update the corresponding enemy slot in Hell Script and use **Save Metadata**.

## How the two views compile

| View | What the compiler reads |
| --- | --- |
| **Pseudo** | Calls, expressions, labels, assignments, jumps and raw instructions. One line can represent multiple register and stack operations. The editor keeps hidden instruction metadata so unchanged lines can replay their original instructions. Edited lines are compiled from the new text. |
| **ASM** | One opcode and one integer operand per instruction. The leading index and the comment after `;` are display aids. To change an instruction, edit its opcode or operand. Changing a comment alone has no effect. |

For a `CALL`, the low 16 bits of the ASM operand hold the function ID and the high 16 bits hold the argument count. For example, `CALL 262685` calls `LoadMek` (541) with four arguments. The argument values come from earlier instructions. Use **Pseudo** for a simple argument edit like the one above.

## Operand reference

The [function help](../src/main/java/com/giga/nexas/controller/BinEditorHelp.java) uses [registered functions](../src/main/java/com/giga/nexas/dto/bsdx/bin/consts/OperandDocRegistry.java) from the [bundled research table](../src/main/resources/research/bin立即数.csv). It displays BSDX call IDs in decimal and hexadecimal. Some functions have incomplete argument descriptions. Undocumented names and multiline selections have no popup.

The editor reads global names from a sibling `__GLOBAL.bin` when available. That file supplies symbols and has no **Open as pseudo code** command. Symbol names can differ between a root script and a MOD copy if the two folders contain different supporting files.

## Regression tests

The [Hell801 regression](../src/test/java/com/giga/nexas/controller/BinPseudoEditorControllerRealHellCompileBackTest.java) checks that the three edits above change only byte offsets `28`, `540` and `1428` in the stock sample. The [editor tests](../src/test/java/com/giga/nexas/controller/BinPseudoEditorBehaviorTest.java) also check an unchanged ASM round trip, navigation, prompts and encoding errors. The [conflict and quoting tests](../src/test/java/com/giga/nexas/controller/BinPseudoEditorSafetyTest.java) check concurrent saves and preserve quoted text containing `//`. The [stress tests](../src/test/java/com/giga/nexas/controller/BinPseudoEditorStressTest.java) cover large searches and repeated failed operations.

These checks cover file contents and editor behavior. A successful compile cannot establish that the chosen unit, AI, resources or victory conditions will work together in a running battle.
