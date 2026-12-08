import os, sys, re, time, subprocess, zipfile, shutil
from pathlib import Path
from PySide6.QtCore import Qt, QTimer, QEvent
from PySide6.QtGui import QDragEnterEvent, QDropEvent
from PySide6.QtWidgets import (QApplication, QMainWindow, QWidget, QVBoxLayout, QHBoxLayout,
    QLabel, QPushButton, QFileDialog, QTextEdit, QFrame, QMessageBox, QLineEdit,
    QDialog, QFormLayout, QDialogButtonBox, QSplitter)

APP = "APK Value Editor"
ROOT = Path(sys.executable).resolve().parent if getattr(sys, "frozen", False) else Path(__file__).resolve().parent
SDK = ROOT / "runtime" / "android-sdk"
ADB = SDK / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")
EMULATOR = SDK / "emulator" / ("emulator.exe" if os.name == "nt" else "emulator")
AVDMANAGER = SDK / "cmdline-tools" / "latest" / "bin" / ("avdmanager.bat" if os.name == "nt" else "avdmanager")\nJRE = ROOT / "runtime" / "jre"
IMAGE = "system-images;android-35;google_apis;x86_64"
AVD = "APKValueEditor"

def run_cmd(args, timeout=30, env=None):
    return subprocess.run([str(x) for x in args], capture_output=True, text=True,
                          timeout=timeout, env=env, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))

class DropPanel(QFrame):
    def __init__(self, callback):
        super().__init__(); self.callback=callback; self.setAcceptDrops(True)
        self.setObjectName("drop")
        l=QVBoxLayout(self); l.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.label=QLabel("APK 파일을 여기에 끌어다 놓으세요")
        self.label.setAlignment(Qt.AlignmentFlag.AlignCenter); self.label.setWordWrap(True)
        l.addWidget(self.label)
    def dragEnterEvent(self,e):
        if e.mimeData().hasUrls(): e.acceptProposedAction()
    def dropEvent(self,e):
        for u in e.mimeData().urls():
            p=u.toLocalFile()
            if p.lower().endswith(".apk"): self.callback(p); return

class ValueDialog(QDialog):
    def __init__(self, x, y, parent=None):
        super().__init__(parent); self.setWindowTitle("숫자 값 선택"); self.setMinimumWidth(360)
        lay=QVBoxLayout(self)
        msg=QLabel("클릭한 위치를 기록했어. 화면 숫자 인식과 실제 메모리 변수 연결은 아직 실험 기능이야.\n현재 표시 숫자를 직접 입력해 스캔 후보를 준비할 수 있어.")
        msg.setWordWrap(True); lay.addWidget(msg)
        form=QFormLayout(); self.visible=QLineEdit(); self.visible.setPlaceholderText("화면에 보이는 숫자")
        self.new=QLineEdit(); self.new.setPlaceholderText("바꾸려는 숫자")
        form.addRow("클릭 좌표", QLabel(f"X={x}, Y={y}"))
        form.addRow("현재 숫자", self.visible); form.addRow("목표 숫자", self.new); lay.addLayout(form)
        self.note=QLabel("실제 게임 내부 변수에 적용되지는 않음"); self.note.setStyleSheet("color:#fbbf24")
        lay.addWidget(self.note)
        buttons=QDialogButtonBox(QDialogButtonBox.StandardButton.Close); buttons.rejected.connect(self.reject); lay.addWidget(buttons)

class MainWindow(QMainWindow):
    def __init__(self):
        super().__init__(); self.setWindowTitle(APP); self.resize(1050,720)
        self.apk=None; self.emu=None; self.device=False; self.avd_ready=False
        self.setStyleSheet("""
        QWidget{background:#111827;color:#e5e7eb;font-family:'Malgun Gothic';font-size:10pt}
        QFrame#card,QFrame#drop{background:#1f2937;border:1px solid #374151;border-radius:12px}
        QFrame#drop{border:2px dashed #64748b;min-height:100px}
        QPushButton{background:#2563eb;color:white;border:0;border-radius:8px;padding:10px 14px}
        QPushButton:hover{background:#1d4ed8} QPushButton:disabled{background:#475569;color:#94a3b8}
        QLineEdit,QTextEdit{background:#0b1220;border:1px solid #475569;border-radius:7px;padding:8px;color:#fff}
        """)
        root=QWidget(); self.setCentralWidget(root); outer=QVBoxLayout(root); outer.setContentsMargins(22,18,22,18); outer.setSpacing(12)
        top=QHBoxLayout(); title=QLabel("APK Value Editor"); title.setStyleSheet("font-size:25pt;font-weight:700")
        top.addWidget(title); top.addStretch(); top.addWidget(QLabel("Windows · Android Emulator runtime")); outer.addLayout(top)
        self.drop=DropPanel(self.load_apk); outer.addWidget(self.drop)
        bar=QHBoxLayout(); self.path=QLabel("선택된 APK 없음"); self.path.setStyleSheet("color:#9ca3af")
        self.open=QPushButton("APK 불러오기"); self.open.clicked.connect(self.pick_apk)
        self.start=QPushButton("에뮬레이터 실행"); self.start.clicked.connect(self.start_emulator)
        self.install=QPushButton("APK 설치 및 실행"); self.install.setEnabled(False); self.install.clicked.connect(self.install_apk)
        bar.addWidget(self.path,1); bar.addWidget(self.open); bar.addWidget(self.start); bar.addWidget(self.install); outer.addLayout(bar)
        split=QSplitter(); self.surface=QFrame(); self.surface.setObjectName("card"); self.surface.setMinimumSize(480,360)
        sl=QVBoxLayout(self.surface); sl.setAlignment(Qt.AlignmentFlag.AlignCenter)
        self.surface_hint=QLabel("Android 화면 영역\n에뮬레이터를 시작하면 별도 창으로 열립니다.\nCtrl + Shift + 클릭 기능은 에뮬레이터 창에서 동작하도록 연결 예정입니다.")
        self.surface_hint.setAlignment(Qt.AlignmentFlag.AlignCenter); self.surface_hint.setWordWrap(True); sl.addWidget(self.surface_hint)
        panel=QFrame(); panel.setObjectName("card"); pl=QVBoxLayout(panel)
        pl.addWidget(QLabel("상태 및 로그"))
        self.log=QTextEdit(); self.log.setReadOnly(True); pl.addWidget(self.log)
        self.scan=QPushButton("Ctrl + Shift + 클릭 도움말"); self.scan.clicked.connect(self.help_values); pl.addWidget(self.scan)
        split.addWidget(self.surface); split.addWidget(panel); split.setSizes([650,330]); outer.addWidget(split,1)
        foot=QLabel("주의: APK 실행은 포함된 Android Emulator 런타임과 PC 가상화 지원이 필요합니다. 화면 숫자 편집과 실제 내부 변수 변경은 별개이며, 현재 값 편집 패널은 좌표/숫자 기록용 프로토타입입니다.")
        foot.setWordWrap(True); foot.setStyleSheet("color:#fbbf24"); outer.addWidget(foot)
        self.surface.installEventFilter(self)
        self.logmsg("프로그램 준비 완료. APK를 선택해 주세요.")
        self.check_runtime()
        self.poll=QTimer(self); self.poll.timeout.connect(self.check_device); self.poll.start(2500)

    def logmsg(self,s): self.log.append(s)
    def check_runtime(self):
        missing=[p for p in (ADB,EMULATOR) if not p.exists()]
        if missing: self.logmsg("Android 런타임 파일이 없습니다. GitHub Actions에서 생성한 Portable ZIP 배포본을 사용하세요.")
        else: self.logmsg("내장 Android Emulator 런타임 확인됨.")

    def pick_apk(self):
        p,_=QFileDialog.getOpenFileName(self,"APK 선택","","Android APK (*.apk)")
        if p: self.load_apk(p)
    def load_apk(self,p):
        try:
            with zipfile.ZipFile(p) as z:
                if "AndroidManifest.xml" not in z.namelist(): raise ValueError("AndroidManifest.xml이 없습니다.")
        except Exception as e:
            QMessageBox.critical(self,"APK 확인 실패",str(e)); return
        self.apk=Path(p); self.path.setText(self.apk.name); self.drop.label.setText(f"선택됨: {self.apk.name}")
        self.install.setEnabled(True); self.logmsg(f"APK 선택: {self.apk} ({self.apk.stat().st_size/1048576:.1f} MB)")

    def start_emulator(self):
        if not ADB.exists() or not EMULATOR.exists():
            QMessageBox.warning(self,"런타임 없음","이 배포본에 Android Emulator 런타임이 포함되지 않았습니다. GitHub Actions에서 만든 Portable ZIP을 사용하세요."); return
        try:
            env=os.environ.copy(); env["ANDROID_HOME"]=str(SDK); env["ANDROID_SDK_ROOT"]=str(SDK)\n            if JRE.exists(): env["JAVA_HOME"]=str(JRE); env["PATH"]=str(JRE/"bin")+os.pathsep+env.get("PATH","")
            if not self.avd_ready:
                if not AVDMANAGER.exists(): raise RuntimeError("avdmanager를 찾을 수 없습니다.")
                cmd=([ "cmd.exe", "/c", str(AVDMANAGER), "-s", "-n", AVD, "-k", IMAGE, "-d", "pixel_6"] if os.name=="nt" else [str(AVDMANAGER),"-s","-n",AVD,"-k",IMAGE,"-d","pixel_6"])
                p=subprocess.run(cmd,input="no\n",capture_output=True,text=True,timeout=90,env=env,
                                 creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0))
                if p.returncode not in (0,): raise RuntimeError((p.stderr or p.stdout)[-1200:])
                self.avd_ready=True
            run_cmd([ADB,"start-server"],timeout=20,env=env)
            self.emu=subprocess.Popen([str(EMULATOR),"-avd",AVD,"-no-snapshot","-gpu","auto"],
                                      env=env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,
                                      creationflags=getattr(subprocess,"CREATE_NO_WINDOW",0))
            self.logmsg("에뮬레이터 시작 요청. 첫 부팅은 몇 분 걸릴 수 있습니다.")
            self.surface_hint.setText("Android Emulator 부팅 중…\n부팅이 완료되면 APK 설치 및 실행을 누르세요.")
        except Exception as e:
            QMessageBox.critical(self,"에뮬레이터 시작 실패",str(e)); self.logmsg(f"오류: {e}")

    def check_device(self):
        if not ADB.exists(): return
        try:
            p=run_cmd([ADB,"devices"],timeout=8)
            ready=any(line.strip().endswith("\tdevice") for line in p.stdout.splitlines()[1:])
            if ready and not self.device: self.logmsg("Android 기기 연결됨."); self.device=True
            if not ready and self.device: self.logmsg("Android 기기 연결 끊김."); self.device=False
        except Exception: pass

    def install_apk(self):
        if not self.apk: return
        if not ADB.exists(): self.logmsg("Android 런타임이 없습니다."); return
        try:
            dev=run_cmd([ADB,"devices"],timeout=10)
            if not any(x.strip().endswith("\tdevice") for x in dev.stdout.splitlines()[1:]):
                QMessageBox.information(self,"에뮬레이터 대기","먼저 에뮬레이터를 실행하고 부팅이 끝날 때까지 기다려 주세요."); return
            self.logmsg("APK 설치 중…")
            p=run_cmd([ADB,"install","-r",self.apk],timeout=240)
            if p.returncode: raise RuntimeError(p.stderr or p.stdout)
            pkg=self.package_name()
            if pkg:
                run_cmd([ADB,"shell","monkey","-p",pkg,"-c","android.intent.category.LAUNCHER","1"],timeout=25)
                self.logmsg(f"설치 및 실행 요청 완료: {pkg}")
            else: self.logmsg("설치는 완료했지만 패키지명을 찾지 못해 자동 실행하지 못했습니다.")
        except Exception as e: QMessageBox.critical(self,"설치 실패",str(e)); self.logmsg(str(e))

    def package_name(self):
        tools=list((SDK/"build-tools").glob("*/aapt.exe"))
        if not tools: return None
        try:
            p=run_cmd([tools[-1],"dump","badging",self.apk],timeout=20)
            m=re.search(r"^package: name='([^']+)'",p.stdout,re.M)
            return m.group(1) if m else None
        except Exception: return None

    def eventFilter(self,obj,event):
        if obj is self.surface and event.type()==QEvent.Type.MouseButtonPress:
            mods=QApplication.keyboardModifiers()
            if mods & Qt.KeyboardModifier.ControlModifier and mods & Qt.KeyboardModifier.ShiftModifier:
                pos=event.position().toPoint(); ValueDialog(pos.x(),pos.y(),self).exec(); return True
        return super().eventFilter(obj,event)

    def help_values(self):
        QMessageBox.information(self,"값 편집 안내",
          "목표 조작: Android 게임 화면에서 Ctrl + Shift를 누른 채 숫자를 클릭하면 좌표와 숫자를 선택하는 창을 엽니다.\n\n"
          "현재 버전은 좌표와 사용자가 입력한 숫자를 기록하는 단계입니다. OCR로 숫자를 자동 판독하거나, 화면 숫자를 실제 게임 변수에 연결해 메모리를 수정하는 기능은 아직 구현되지 않았습니다. APK만으로 모든 게임의 내부 변수를 자동으로 찾아 바꾸는 것은 불가능할 수 있습니다.")

    def closeEvent(self,e):
        # Do not kill emulator automatically; user may still be using it.
        e.accept()

if __name__=="__main__":
    app=QApplication(sys.argv); w=MainWindow(); w.show(); sys.exit(app.exec())
