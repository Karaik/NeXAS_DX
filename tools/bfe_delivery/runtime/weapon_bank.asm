; DiveX uses a shared 96-byte state vector and a parallel DWORD counter
; vector. Their live length is 256. The on-disk state prefix, development
; records and resume counters each describe exactly 153 entries.

; The native loop already zeroed this row, checked the vector bounds and
; stored ESI at offset 0. Let the actual Kou MEK length, not the current
; number of added actions, determine which extra rows need a template.
weapon_template:
    cmp esi, 153
    jae extended_weapon
    mov ecx, dword ptr [0x86ce04]
    jmp 0x4566ce
extended_weapon:
    pushad
    add edi, ecx
    call kou_weapon_heat
    popad
    jmp 0x45679d

; ESI = weapon index, EDI = 96-byte row. Check both native vectors.
; A pre-MOD catalog has no additional template. No hardcoded heat values.
kou_weapon_heat:
    mov eax, [0x86ce04]
    test eax, eax
    jz kou_heat_done
    mov ecx, [eax + 0x10]
    test ecx, ecx
    jz kou_heat_done
    cmp ecx, [eax + 0x14]
    jae kou_heat_done
    mov edx, [ecx]
    test edx, edx
    jz kou_heat_done
    mov eax, [edx + 0x6c]
    test eax, eax
    jz kou_heat_done
    lea ecx, [eax + esi*4]
    cmp ecx, [edx + 0x70]
    jae kou_heat_done
    mov eax, [ecx]
    test eax, eax
    jz kou_heat_done
    mov ecx, [eax + 0x68]
    mov edx, [eax + 0x6c]
    mov [edi + 8], ecx
    mov [edi + 12], edx
    mov [edi + 16], edx
    cmp dword ptr [0x86cd54], 0
    jne kou_heat_done
    mov dword ptr [edi + 4], 2
kou_heat_done:
    ret

; Keep the size check, length prefix and payload in agreement even when
; working with a shorter vector. Preserve the caller's row count.
weapon_bytes_eax:
    mov ecx, eax
    jmp weapon_bytes
weapon_bytes_edi:
    mov ecx, edi
weapon_bytes:
    cmp ecx, 153
    jbe weapon_bytes_ready
    mov ecx, 153
weapon_bytes_ready:
    imul ecx, ecx, 96
    ret

; Loading a second save in one process must never carry over the first
; player's high rows. Only rebuild a complete expanded vector. Preserve
; the native read destination in ECX and the validated file size in EDI.
weapon_load_rows:
    mov ecx, [esi + 0x52f8]
    pushfd
    pushad
    test ecx, ecx
    jz weapon_rows_done
    mov edx, [esi + 0x52fc]
    sub edx, ecx
    cmp edx, 0x6000
    jne weapon_rows_done
    lea edi, [ecx + 0x3960]
    mov edx, 153
    xor eax, eax
    cld
weapon_row:
    mov [edi], edx
    add edi, 4
    mov ecx, 23
    rep stosd
    inc edx
    cmp edx, 256
    jb weapon_row
weapon_rows_done:
    popad
    popfd
    ret

; The resume reader consumes 0x264 bytes unconditionally. Do not shift
; any following record. The high counters start at zero on resume.
weapon_load_counters:
    mov edx, [ebx + 0x5374]
    pushfd
    pushad
    test edx, edx
    jz weapon_counters_done
    mov ecx, [ebx + 0x5378]
    sub ecx, edx
    cmp ecx, 0x400
    jne weapon_counters_done
    lea edi, [edx + 0x264]
    mov ecx, 103
    xor eax, eax
    cld
    rep stosd
weapon_counters_done:
    popad
    popfd
    ret

; The permanent Kou development history contains five arrays of 153 x
; 208 bytes. Only bypass those three writes for non-development slots.
; The following human-player counter and the native vtable are unchanged.
weapon_kou_statistics:
    cmp dword ptr [esi + 0x50], 153
    jae no_development_stats
    mov eax, [ecx]
    jmp dword ptr [eax + 0x140]
no_development_stats:
    xor eax, eax
    ret

; The resume header identifies the player *after* loading rows. Wait
; until 676E7D to restore levels. MEKs may not be loaded yet.
; The new skills have the same heat curve as Kou 25/53. Copy the three
; original fields from the prefix just read, never the source level/XP.
weapon_resume_player:
    pushad
    mov edi, [0x875fa0]
    test edi, edi
    jz resume_ready
    mov eax, [0x875fa4]
    sub eax, edi
    cmp eax, 0x6000
    jne resume_ready
    push edi
    mov esi, 153
    add edi, 0x3960
resume_template:
    xor eax, eax
    cmp dword ptr [0x86cd54], 0
    jne resume_level
    mov eax, 2
resume_level:
    mov [edi + 4], eax
    call kou_weapon_heat
    inc esi
    add edi, 96
    cmp esi, 256
    jb resume_template
    pop edi
    cld
    lea esi, [edi + 0x968]
    add edi, 0x3968
    mov ecx, 3
    rep movsd dword ptr es:[edi], dword ptr [esi]
    add esi, 0xa74
    add edi, 84
    mov ecx, 3
    rep movsd dword ptr es:[edi], dword ptr [esi]
resume_ready:
    popad
    jmp 0x5e1060
