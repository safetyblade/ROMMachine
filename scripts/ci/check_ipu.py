"""Compile the pinned IPU VLC tables and patched decoder operations with a bit-reader fixture."""
from pathlib import Path
import subprocess
import sys
import tempfile

root = Path(sys.argv[1])
ipu = root / 'pcsx2/IPU'
s = (ipu / 'IPU_MultiISA.cpp').read_text()
start = s.index('static int GetMacroblockModes()')
modes = s[start:s.index('\n}', start)+2]
start = s.index('u32 len = 0;', s.index('case 1://Macroblock Type'))
decode = s[start:s.index('ipuRegs.cmd.DATA = modes;',start)]
start = s.index('if (!decoder.macroblock_modes)',s.index('decoder.macroblock_modes = GetMacroblockModes();'))
invalid = s[start:s.index('if (decoder.macroblock_modes & MACROBLOCK_QUANT)', start)]
motion = next(l for l in s.splitlines() if 'ipuRegs.cmd.DATA' in l and 'delta ^ sign' in l and 'tab->len + 1' in l)
db = (root / 'bin/resources/GameIndex.yaml').read_text()
for crc in ('F64D1146','FDF6D8C2','37CA944E','F3773B92'):
    assert crc not in db
code = r"""
#include <cassert>
using s8=signed char;
#include "mpeg2_vlc.h"
using u32=unsigned;
struct { int coding_type, frame_pred_frame_dct=1, picture_structure=FRAME_PICTURE, macroblock_modes; } decoder;
struct { void Warning(const char*){} } DevCon;
struct { struct {int ECD,SCD;} ctrl; struct {u32 DATA;} cmd;} ipuRegs;
u32 bits=0, used=0;
u32 UBITS(int n){return bits>>(32-n);}
void DUMPBITS(int n){used+=n;bits<<=n;}
u32 GETBITS(int n){auto v=UBITS(n);DUMPBITS(n);return v;}
""" + modes + """
u32 vdec(int type,u32 value) {
 decoder.coding_type=type;bits=value;used=0;
""" + decode + """
 return modes;
}
bool finished=false;
void finishmpeg2sliceIDEC(){finished=true;}
bool idec(){
 decoder.macroblock_modes=GetMacroblockModes();
""" + invalid + """
 return false;
 idec_load_top: return true;
}
int main(){
 assert(vdec(I_TYPE,0x80000000)==0x10001 && used==1);
 assert(vdec(P_TYPE,0x04000000)==0x60011 && used==6);
 assert(!vdec(I_TYPE,0x01234567) && !used);
 assert(idec() && finished && ipuRegs.ctrl.ECD && !ipuRegs.ctrl.SCD && bits==0x01234567);
 int delta=3,sign=-1;
 struct {int len=4;} t,*tab=&t;
""" + motion + """
 assert(ipuRegs.cmd.DATA==0x5fffd);
}
"""
with tempfile.TemporaryDirectory() as tmp:
    binary = Path(tmp) / 'decoder'
    subprocess.run(['c++','-std=c++20','-I',ipu,'-x','c++','-','-o',binary], input=code, text=True, check=True)
    subprocess.run([binary], check=True)
print('IPU invalid IDEC, I/P VDEC lengths, signed motion and database passed')
