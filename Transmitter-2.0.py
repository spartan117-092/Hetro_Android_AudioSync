import socket
import time
import struct
import pyaudio
import audioop
from zeroconf import ServiceBrowser, Zeroconf

# --- CONFIGURATION ---
PORT = 8888
SERVICE_TYPE = "_audio-sync._tcp.local."

CHUNK = 2048
FORMAT = pyaudio.paInt16
CHANNELS = 1
RATE = 48000

# --- PACKET TYPES ---
PACKET_SYNC = 1
PACKET_START = 2
PACKET_AUDIO = 3


def get_vbcable_device_index(p):
    print("\n--- SCANNING FOR VB-CABLE ---")
    for i in range(p.get_device_count()):
        dev = p.get_device_info_by_index(i)
        if "CABLE Output" in dev.get('name'):
            print(f"[OK] Found VB-Cable at Index: {i}")
            return i
    print("[!] VB-Cable not found. Defaulting to system default input.")
    return None


class DiscoveryListener:
    def __init__(self):
        self.found_ips = []

    def add_service(self, zc, type_, name):
        info = zc.get_service_info(type_, name)
        if info:
            ip = socket.inet_ntoa(info.addresses[0])
            if ip not in self.found_ips:
                self.found_ips.append(ip)
                print(f"[FOUND] Receiver: {name} at {ip}")

    def update_service(self, zc, type_, name):
        pass

    def remove_service(self, zc, type_, name):
        pass


class MasterConductor:
    def __init__(self, port):
        self.port = port
        self.sockets = {}
        self.p = pyaudio.PyAudio()
        self.ips = []

    # ============================================================
    # CONNECTION PHASE
    # ============================================================
    def connect_all(self, ips):
        self.ips = ips
        self.sockets = {}
        self.ready_states = {
            ip: {
                "synced": False
            }
            for ip in ips
        }

        print("\n--- PHASE 0: CONNECTING ---")
        for ip in self.ips:
            try:
                s = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
                s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
                s.connect((ip, self.port))
                s.setblocking(False)
                self.sockets[ip] = s
                print(f"[SUCCESS] Connected to {ip}")
            except Exception as e:
                print(f"[FAIL] Could not connect to {ip}: {e}")
        return len(self.sockets) > 0

    # ============================================================
    # CLOCK SYNC PHASE (PACKET TYPE 1)
    # ============================================================
    def sync_clocks(self):
        if not self.sockets:
            return

        print("\n--- PHASE 1: NTP SYNC ---")
        
        master_time = int(time.time() * 1000)
        payload = struct.pack("!Q", master_time)
        header = struct.pack("!BI", PACKET_SYNC, len(payload))
        packet = header + payload

        for sock in self.sockets.values():
            try:
                sock.sendall(packet)
            except:
                pass

        start_wait = time.time()
        while not all(self.ready_states[ip]["synced"] for ip in self.sockets):
            if time.time() - start_wait > 5:
                break

            for ip, sock in list(self.sockets.items()):
                if not self.ready_states[ip]["synced"]:
                    try:
                        # Note: The Android side still returns text confirmation
                        data = sock.recv(1024).decode()
                        if "OK_SYNC" in data:
                            self.ready_states[ip]["synced"] = True
                            print(f"[READY] {ip} clock aligned.")
                        else:
                            print("Clock error no reply")
                            break
                    except:
                        pass

            time.sleep(0.01)

    # ============================================================
    # STREAM + SYNC
    # ============================================================
    def stream_and_sync(self):
        if not self.sockets:
            return

        vb_index = get_vbcable_device_index(self.p)

        stream = self.p.open(
            format=FORMAT,
            channels=CHANNELS,
            rate=RATE,
            input=True,
            input_device_index=vb_index,
            frames_per_buffer=CHUNK
        )

        print("\n--- PHASE 2: PREPARING STREAM ---")

        try:
            # ----------------------------------------------------
            # CLEAR OLD AUDIO
            # ----------------------------------------------------
            print("Clearing stale VB-Cable audio...")
            for _ in range(40):
                stream.read(CHUNK, exception_on_overflow=False)

            # ----------------------------------------------------
            # SEND START TRIGGER (PACKET TYPE 2)
            # ----------------------------------------------------
            print("\n--- PHASE 3: SENDING START TRIGGER ---")
            delay_ms = 5000
            trigger_time = int(time.time() * 1000) + delay_ms

            payload = struct.pack("!Q", trigger_time)
            header = struct.pack("!BI", PACKET_START, len(payload))
            packet = header + payload

            for sock in self.sockets.values():
                try:
                    sock.sendall(packet)
                except:
                    pass

            print(f"Trigger sent for: {trigger_time}")

            # ----------------------------------------------------
            # CRITICAL GAP
            # ----------------------------------------------------
            print("Waiting before PCM transmission...")
            time.sleep(1.0)

            # ----------------------------------------------------
            # AUDIO packet STREAMING (PACKET TYPE 3) WITH PERIODIC SYNC
            # ----------------------------------------------------
            print("\n--- PHASE 4: PACKET STREAMING WITH RESYNC ---")

            sequence_number = 0
            last_sync = time.time()

            while self.sockets:
                # --- PERIODIC RESYNC CHECK (Every 60 Seconds) ---
                if time.time() - last_sync >= 60:
                    master_time = int(time.time() * 1000)
                    sync_payload = struct.pack("!Q", master_time)
                    sync_header = struct.pack("!BI", PACKET_SYNC, len(sync_payload))
                    sync_packet = sync_header + sync_payload

                    for ip, sock in list(self.sockets.items()):
                        try:
                            sock.sendall(sync_packet)
                        except:
                            print(f"\n[LOST] {ip} disconnected during Resync.")
                            del self.sockets[ip]

                    print("[SYNC] Periodic Resync sent")
                    last_sync = time.time()

                # --- AUDIO CAPTURE & SEND ---
                audio_data = stream.read(CHUNK, exception_on_overflow=False)
                capture_time = int(time.time() * 1000)
                play_time = capture_time + delay_ms

                # Payload: Sequence (8 bytes) + Play Time (8 bytes) + PCM Raw Data
                payload = struct.pack("!QQ", sequence_number, play_time) + audio_data
                header = struct.pack("!BI", PACKET_AUDIO, len(payload))
                packet = header + payload

                sequence_number += 1

                for ip, sock in list(self.sockets.items()):
                    try:
                        sock.sendall(packet)
                    except:
                        print(f"\n[LOST] {ip} disconnected.")
                        del self.sockets[ip]

        except KeyboardInterrupt:
            print("\nManual stop.")
        finally:
            stream.stop_stream()
            stream.close()
            for s in self.sockets.values():
                try:
                    s.close()
                except:
                    pass
            print("Cleanup complete. Returning to Discovery.")


# ============================================================
# DISCOVERY
# ============================================================
def discover_receivers(seconds=5):
    print(f"\n--- DISCOVERY: Scanning ({seconds}s) ---")
    zeroconf = Zeroconf()
    listener = DiscoveryListener()
    browser = ServiceBrowser(zeroconf, SERVICE_TYPE, listener)
    time.sleep(seconds)
    zeroconf.close()
    return listener.found_ips


# ============================================================
# MAIN LOOP
# ============================================================
if __name__ == "__main__":
    conductor = MasterConductor(PORT)

    while True:
        discovered_ips = discover_receivers(seconds=5)

        if not discovered_ips:
            print("[!] No receivers found. Retrying...")
            continue

        if conductor.connect_all(discovered_ips):
            conductor.sync_clocks()
            conductor.stream_and_sync()

        print("\n[RESTARTING] Connection lost or session ended.")
        time.sleep(2)