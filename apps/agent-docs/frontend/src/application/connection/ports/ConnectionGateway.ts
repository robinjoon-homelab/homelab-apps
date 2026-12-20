import type {
  Approval,
  AgentAccount,
  Permissions,
  Connection,
  IssuedToken,
  OAuthRequest,
  ScriptTokenRequest,
} from '../../../domain/connection/connection';

export interface ConnectionGateway {
  list(): Promise<Connection[]>;
  issueScriptToken(request: ScriptTokenRequest): Promise<IssuedToken>;
  accounts(): Promise<AgentAccount[]>;
  update(id: string, grant: Permissions): Promise<void>;
  revoke(connectionId: string): Promise<void>;
}

export interface OAuthRequestGateway {
  get(requestId: string): Promise<OAuthRequest>;
  /** Returns the URL to send the browser to (back to the MCP client). */
  approve(requestId: string, approval: Approval): Promise<string>;
  deny(requestId: string): Promise<string>;
}
