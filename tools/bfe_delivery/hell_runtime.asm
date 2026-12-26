; DiveX 1.08. This directory is appended to the selector's read/execute
; section in the last PS2 batch. Nothing in the extension is writable.
.long attack_check
.long clears
.long attempts
.long 0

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
    cmp dword ptr [0x870ca0], 241
    jae choose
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
