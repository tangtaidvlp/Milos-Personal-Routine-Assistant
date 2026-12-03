#!/bin/bash
# One-time setup of the EC2 instance (Amazon Linux 2023, x86_64).
# Run on the instance: sudo bash ec2-setup.sh
# Safe to re-run; each step skips what is already done.
set -euo pipefail                         # Stop on any error, unset variable, or failed pipe step

# 1. Docker
sudo dnf install -y docker                     # Install Docker from Amazon Linux's package repo (-y: no prompt)
sudo systemctl enable --now docker             # Start Docker now (--now) and on every boot (enable)
sudo usermod -aG docker ec2-user               # Let ec2-user run docker without sudo (next login); root-equivalent

# 2. Compose plugin (not bundled with AL2023's docker package)
mkdir -p /usr/local/lib/docker/cli-plugins   # Folder where Docker looks for CLI plugins (-p: no error if it exists)
curl -fSL https://github.com/docker/compose/releases/latest/download/docker-compose-linux-x86_64 \
  -o /usr/local/lib/docker/cli-plugins/docker-compose   # Download the latest x86_64 Compose binary (-f: fail on HTTP error, -L: follow redirects)
chmod +x /usr/local/lib/docker/cli-plugins/docker-compose   # Make it executable; now "docker compose" works

# 3. 2 GB swap: safety net against the OOM killer on a 2 GB instance
if ! swapon --show | grep -q /swapfile; then   # Skip if the swap file is already active
  sudo dd if=/dev/zero of=/swapfile bs=1M count=2048   # Create a 2 GB file of zeros (2048 blocks of 1 MB)
  sudo chmod 600 /swapfile                     # Root only: it may hold copies of memory, incl. secrets
  sudo mkswap /swapfile                        # Format the file as swap space
  sudo swapon /swapfile                        # Turn swap on now
  sudo grep -q '^/swapfile' /etc/fstab || echo '/swapfile none swap sw 0 0' >> /etc/fstab   # Turn it on at every boot (added once)
fi

# 4. App folder; secrets file readable by root only (fill it in by hand)
mkdir -p /opt/app                         # Deploy target: the CD workflow writes the compose file and Caddyfile here
touch /opt/app/.env                       # Create an empty secrets file (keeps existing content if present)
chmod 600 /opt/app/.env                   # Root read/write only

# 5. Bring the stack up on boot (compose reads /opt/app/.env itself)
# Write a systemd unit file; the quoted 'EOF' stops the shell from expanding anything inside.
cat > /etc/systemd/system/routinemanager.service <<'EOF'
[Unit]
Description=Routine Manager
# Needs Docker, and must start after it
Requires=docker.service
After=docker.service

[Service]
# Runs a command once rather than staying in the foreground
Type=oneshot
# Counts as "active" after the command exits, so ExecStop runs at shutdown
RemainAfterExit=yes
# Folder holding docker-compose.prod.yml, Caddyfile and .env
WorkingDirectory=/opt/app
# Start Caddy, app and Postgres in the background
ExecStart=/usr/bin/docker compose -f docker-compose.prod.yml up -d
# Stop and remove the containers on shutdown (volumes are kept)
ExecStop=/usr/bin/docker compose -f docker-compose.prod.yml down

[Install]
# Start during normal boot
WantedBy=multi-user.target
EOF
systemctl daemon-reload                   # Make systemd read the new unit file
systemctl enable routinemanager           # Start it on boot; not --now: the first CD run writes the compose file

# Show what was installed
docker --version                          # Docker version
docker compose version                    # Compose plugin version
free -h                                   # Memory and swap, human-readable
echo "Done. Next: put DB_PASSWORD and GEMINI_API_KEY in /opt/app/.env, then run the CD workflow."
