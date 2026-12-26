; DiveX 1.08. This directory is appended to the selector's read/execute
; section in the last PS2 batch. Nothing in the extension is writable.
.long attack_check
.long clears
.long attempts
.long copy_plugins
.long exit_timer
.long save_plugin

; CCpu::choose(kind, chance), thiscall. 6604C0 requests motion separately
; at 6606A6. Delay attack and reactive choices only, without freezing movement.
; Stock actors, party allies, previews and other modes retain native controls.
attack_check:
    cmp dword ptr [0x86cd58], 6
    jne choose
    cmp dword ptr [0x86cd5c], 4
    jne choose
    cmp word ptr [0x870c9c], 0
    je choose
    mov eax, [ecx + 4]
    test eax, eax
    jz choose
    cmp dword ptr [eax + 0x1594], 2
    jne choose
    mov eax, [eax + 0x158]
    test eax, eax
    jz choose
    mov eax, [eax + 0x2c]
    sub eax, 103
    cmp eax, 23
    ja choose
    cmp dword ptr [0x870ca0], 241
    jb hold_attack
    ; A zero-HP player can remain airborne while a combo resolves. Refuse
    ; new attacks on that player, but let in-flight actions finish normally.
    ; Other potential targets (including allies) remain valid.
    test byte ptr [0x8755ac], 4
    jz choose
    mov eax, [0x86cf88]
    test eax, eax
    jz choose
    cmp dword ptr [eax + 0x161c], 0
    jg choose
    mov edx, [ecx + 4]
    cmp [edx + 0x14b8], eax
    jne choose
hold_attack:
    mov eax, -1
    ret 8
choose:
    jmp 0x660120

; 6FF190/6FF220 enter these tails only for rows beyond index 138.
; Each native update increments the selected player's 16-bit value BEFORE
; calling the aggregate getter/setter. Sum those same persisted vectors.
; The original global setters already skip the tail. Leave them that way:
; extending the original arrays would overwrite unrelated game variables.
clears:
    mov edx, 4224
    jmp history
attempts:
    mov edx, 4248
history:
    xor eax, eax
    mov ecx, [ebp + 8]
    cmp ecx, 256
    jae finished
    push esi
    push edi
    push ebx
    mov esi, [0x875f54]
    mov edi, [0x875f58]
    test esi, esi
    jz restore
    shl ecx, 1
loop_player:
    cmp esi, edi
    jae restore
    mov ebx, [esi + edx + 12]
    test ebx, ebx
    jz next_player
    add ebx, ecx
    cmp ebx, [esi + edx + 16]
    jae next_player
    movzx ebx, word ptr [ebx]
    add eax, ebx
next_player:
    add esi, 4336
    jmp loop_player
restore:
    pop ebx
    pop edi
    pop esi
finished:
    mov esp, ebp
    pop ebp
    ret

; A normal PlugIn.dat ID has four bytes in a 433-entry block. The stock
; program copies only entries 0..305. The normal saved block starts at
; 0x872a8c, the active one at 0x8750e4. Extend only the live menu transfer.
; Do not grow the fixed 306-entry replay snapshot followed by equipment.
copy_plugins:
    test dword ptr [esi + 1224], 12
    jnz copy_ready
    ; A pre-upgrade config has no on/off choice. 02 = available, 04 = ON,
    ; 20 = ordinary item. Once the user selects OFF (08), keep that choice.
    mov dword ptr [esi + 1224], 0x26
copy_ready:
    mov ecx, 307
    ret

; The normal menu writes its 306 flags back six at a time (51F6D0).
; That loop must not run a 52nd time and touch the five spare slots.
; Copy only the extra option and honour the native session-only flag.
; The ES branch skips this site entirely.
save_plugin:
    mov eax, [esi + 0x210]
    cmp eax, 0x8750e4
    jne save_done
    mov eax, [eax + 1224]
    test eax, 0x100
    jnz save_done
    mov [0x872f54], eax
save_done:
    mov eax, 8
    ret

; The game consumes -999 through its standard death, revive, effects and
; scoring path. The current player alone may finish immediately at 0 HP.
; Preserve scripted removals, practice, previews and the enemy's Over Killer.
exit_timer:
    mov eax, [esi + 0x1908]
    test eax, eax
    js leave_timer
    cmp esi, dword ptr [0x86cf88]
    jne leave_timer
    cmp dword ptr [esi + 0x161c], 0
    jne leave_timer
    cmp dword ptr [esi + 0x1618], 0
    jle leave_timer
    cmp byte ptr [0x86cd23], 0
    jne leave_timer
    cmp dword ptr [0x86cd58], 2
    je leave_timer
    cmp dword ptr [esi + 0x18a4], 20
    je leave_timer
    test byte ptr [0x8755ac], 4
    jz leave_timer
    mov eax, -999
    mov [esi + 0x1908], eax
leave_timer:
    ret
