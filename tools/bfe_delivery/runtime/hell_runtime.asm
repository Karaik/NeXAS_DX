; DiveX 1.08. This directory is appended to the selector's read/execute
; section in the last PS2 batch. Nothing in the extension is writable.
.long attack_check
.long clears
.long attempts
.long copy_plugins
.long exit_timer
.long save_plugin
.long record_exit
.long combat_bonus
.long check_price
.long pay_coin
.long account_cost
.long camera_distance
.long camera_airborne
.long weapon_template
.long weapon_bytes_eax
.long weapon_bytes_edi
.long weapon_load_rows
.long weapon_load_counters
.long weapon_kou_statistics
.long weapon_resume_player
.long true_break
.long true_gather
.long true_sphere
.long true_air

; CCpu::choose(kind, chance), thiscall. 6604C0 requests motion separately
; at 6606A6. Delay attack and reactive choices only, without freezing movement.
; Extra Hell rows may include stock pilots. Their first attack uses the same
; opening grace as an imported opponent. Allies and other modes stay native.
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
    cmp dword ptr [0xca7538], 100
    jb check_import
    cmp dword ptr [0xca7538], 256
    jb grace
check_import:
    mov eax, [eax + 0x158]
    test eax, eax
    jz choose
    mov eax, [eax + 0x2c]
    sub eax, 103
    cmp eax, 23
    ja choose
grace:
    cmp dword ptr [0x870ca0], 241
    jb hold_attack
    ; A zero-HP player can remain airborne while a combo resolves. Refuse
    ; new attacks on that player, but let in-flight actions finish normally.
    ; Other potential targets (including allies) remain valid.
    call exit_enabled
    jnc choose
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
    ; The four newly used slots used to contain padding (often 0x20).
    ; A fresh slot must show a price, not silently unlock a bonus.
    push eax
    mov ecx, 4
init_price:
    mov eax, [esi + 1224 + ecx * 4]
    and eax, 0x3f
    cmp eax, 0x26
    je init_next
    cmp eax, 0x2a
    je init_next
    cmp eax, 0x1a
    je init_next
    mov dword ptr [esi + 1224 + ecx * 4], 0x1a
init_next:
    loop init_price
    pop eax
    ; 311..314 are unlocked camera controls. Old saves have uninitialized
    ; padding here. A deliberate OFF must survive returning from every menu.
    push eax
    mov ecx, 4
init_camera:
    mov eax, [esi + 1240 + ecx * 4]
    and eax, 0x3f
    cmp eax, 0x26
    je init_camera_next
    cmp eax, 0x2a
    je init_camera_next
    mov dword ptr [esi + 1240 + ecx * 4], 0x2a
init_camera_next:
    loop init_camera
    pop eax
    mov ecx, 315
    ret

; The normal menu writes its 306 flags back six at a time (51F6D0).
; That loop must not run a 52nd time and touch the extra slots.
; Copy only the nine extra options and honour the native session-only flag.
; The ES branch skips this site entirely.
save_plugin:
    mov eax, [esi + 0x210]
    cmp eax, 0x8750e4
    jne save_done
    push ecx
    push edx
    mov ecx, 9
save_one:
    mov edx, [eax + 1220 + ecx * 4]
    test edx, 0x100
    jnz save_next
    mov [0x872f50 + ecx * 4], edx
save_next:
    loop save_one
    pop edx
    pop ecx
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
    call exit_enabled
    jnc leave_timer
    mov eax, -999
    mov [esi + 0x1908], eax
leave_timer:
    ret

; At 44622D the caller has set ESI to the live plug-ins and ECX to 306.
; Keep the native copy size. After it, ESI points at ID 306 and EDI at
; seed + 1260 (equipment). The final DWORD at +2728 is in the unused
; 64-byte tail after fields 665 and 666. NX v1 stores only the ON bit.
record_exit:
    lea edi, [esp + 0x38]
    rep movsd dword ptr es:[edi], dword ptr [esi]
    mov ecx, [esi]
    and ecx, 4
    or ecx, 0x4e580100
    mov [edi + 0x5bc], ecx
    ; Keep NX1 intact. NX2 is an independent tag at seed + 2724.
    push eax
    call live_bonus_mask
    or eax, 0x4e580200
    mov [edi + 0x5b8], eax
    pop eax
    xor ecx, ecx
    ret

; CF is the effective setting. Replay playback (4492D0, 4C2A40) uses
; 86F700 + 44 as its seed. A return from playback clears 86CD24.
; Older / unknown tags use the native timer. Never edit either menu block.
exit_enabled:
    cmp dword ptr [0x86cd24], 0
    jne replay_exit
    bt dword ptr [0x8755ac], 2
    ret
replay_exit:
    cmp dword ptr [0x8701d4], 0x4e580104
    jne legacy_exit
    stc
    ret
legacy_exit:
    clc
    ret

; IDs 307..310 are paid +1000 HP, +1000 HP, +1 booster, +1 booster.
; A menu item must be visible, purchased AND enabled. The native session flag
; does not change the effective setting. Preserve EDX and ECX for callers.
live_bonus_mask:
    push ecx
    push edx
    mov ecx, 4
    xor eax, eax
mask_bit:
    shl eax, 1
    mov edx, [0x8755ac + ecx * 4]
    and edx, 0x3f
    cmp edx, 0x26
    jne mask_next
    inc eax
mask_next:
    loop mask_bit
    ; The original HP and boost parents control their new children too.
    ; Switching off a parent must not erase a purchase or a child preference.
    test byte ptr [0x875134], 4
    jnz check_boost_parent
    and al, 12
check_boost_parent:
    test byte ptr [0x875114], 4
    jnz parent_mask_done
    and al, 3
parent_mask_done:
    pop edx
    pop ecx
    ret

; At both 62D130 call sites ECX is the stats block and ESI is CUnit.
; Adjust the supplied modifier once, never the already accumulated result.
; 62D130 sets the base HP to 1000, and the stock extensions supply 0..1000.
combat_bonus:
    cmp dword ptr [esi + 32], 0
    jne native_bonus
    cmp dword ptr [esi + 40], 1
    jne native_bonus
    cmp byte ptr [0x86cd23], 0
    jne native_bonus
    cmp dword ptr [0x86cd58], 2
    je native_bonus
    cmp dword ptr [0x86cd5c], 1
    je bonus_mode
    cmp dword ptr [0x86cd5c], 4
    jne native_bonus
bonus_mode:
    cmp dword ptr [0x86cd24], 0
    jne replay_bonus
    call live_bonus_mask
    jmp apply_bonus
replay_bonus:
    mov eax, [0x8701d0]
    xor eax, 0x4e580200
    cmp eax, 15
    ja native_bonus
apply_bonus:
    cmp dword ptr [esp + 8], 0
    jne extra_boost
    test al, 1
    jz hp_second
    add dword ptr [esp + 12], 1000
hp_second:
    test al, 2
    jz native_bonus
    add dword ptr [esp + 12], 1000
    jmp native_bonus
extra_boost:
    test al, 4
    jz boost_second
    inc dword ptr [esp + 12]
boost_second:
    test al, 8
    jz native_bonus
    inc dword ptr [esp + 12]
native_bonus:
    jmp 0x624720

; The normal Hell and Survival screens reset the transient Force counter.
; Only the four new IDs use the persistent coin wallet (452EB0). Leave
; the other prices and the entire Quest shop on their native accounts.
check_price:
    mov ebx, [ebp + 0x20c]
    cmp ebx, 0x8750dc
    jne price_ready
    cmp edi, 307
    jb price_ready
    cmp edi, 310
    ja price_ready
    mov ebx, 0x875f78
price_ready:
    ret

; At 51FC79 the native confirmation has already selected a valid table row.
; Debit with the native coin routine to preserve the spending statistics.
pay_coin:
    mov edx, [edx + ecx + 0x14]
    cmp eax, 0x8750dc
    jne native_force
    cmp ebx, 307
    jb native_force
    cmp ebx, 310
    ja native_force
    mov ecx, [edi + 0x210]
    test dword ptr [ecx + ebx * 4], 0x10
    jz cancel_payment
    test edx, edx
    jle cancel_payment
    cmp [0x875f78], edx
    jl cancel_payment
    neg edx
    push 0
    push edx
    mov ecx, 0x870ca8
    call 0x452ed0
    jmp 0x51fc7f
native_force:
    sub [eax], edx
    jmp 0x51fc7f
cancel_payment:
    pop edi
    pop esi
    pop ebx
    ret 4

; Stock Force spent is tracked separately from coins.
account_cost:
    cmp ebx, 307
    jb add_force
    cmp ebx, 310
    ja add_force
    cmp dword ptr [edi + 0x20c], 0x8750dc
    je cost_done
add_force:
    add [0x873814], eax
cost_done:
    ret
