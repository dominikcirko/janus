import { LogStreamFrame } from './log-stream.model';

const MAX_FRAME_LENGTH = 1_048_576;

export class LogStreamParser {
  private pending = '';
  private event = '';
  private data: string[] = [];
  private frameLength = 0;

  constructor(private readonly emit: (frame: LogStreamFrame) => void) {}

  push(chunk: string): void {
    this.pending += chunk;
    let end: number;
    while ((end = this.pending.search(/[\r\n]/)) !== -1) {
      if (this.pending[end] === '\r' && end === this.pending.length - 1) {
        break;
      }
      const line = this.pending.slice(0, end);
      const terminatorLength = this.pending[end] === '\r' && this.pending[end + 1] === '\n' ? 2 : 1;
      this.pending = this.pending.slice(end + terminatorLength);
      this.readLine(line);
    }
    this.requireBoundedFrame(this.pending.length);
  }

  finish(): void {
    if (this.pending.endsWith('\r')) {
      this.push('\n');
    }
  }

  private readLine(line: string): void {
    this.frameLength += line.length + 1;
    this.requireBoundedFrame();
    if (line === '') {
      const frame = this.data.length ? { event: this.event || 'message', data: this.data.join('\n') } : null;
      this.event = '';
      this.data = [];
      this.frameLength = 0;
      if (frame !== null) {
        this.emit(frame);
      }
      return;
    }
    if (line.startsWith(':')) {
      return;
    }
    const colon = line.indexOf(':');
    const field = colon === -1 ? line : line.slice(0, colon);
    let value = colon === -1 ? '' : line.slice(colon + 1);
    if (value.startsWith(' ')) {
      value = value.slice(1);
    }
    if (field === 'event') {
      this.event = value;
    } else if (field === 'data') {
      this.data.push(value);
    }
  }

  private requireBoundedFrame(pendingLength = 0): void {
    if (this.frameLength + pendingLength > MAX_FRAME_LENGTH) {
      throw new Error('A live log event exceeded the supported size. Reconnect to continue.');
    }
  }
}
