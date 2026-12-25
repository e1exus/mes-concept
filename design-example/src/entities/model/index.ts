export type Locale = 'ru' | 'en';
export type Role = 'admin' | 'member';
export type Lane = 'todo' | 'doing' | 'done';
export type Kind = 'code' | 'study' | 'design';
export interface User { id: string; name: string; email: string; avatar?: string }
export interface Board { id: string; name: string; createdAt: string; groupCode?: string }
export interface Membership { id: string; boardId: string; userId: string; role: Role }
export interface Invitation { id: string; boardId: string; authorId: string; email: string; createdAt: string; expiresAt: string; acceptedAt?: string }
export interface TreatAssessment {
  difficulty: 'easy' | 'medium' | 'hard';
  treat: 'jam-cookie' | 'macaron' | 'brownie';
  calories: number;
  protein: number;
  fat: number;
  carbs: number;
}
export interface Deadline { id: string; boardId: string; authorId: string; title: string; description: string; kind: Kind; createdAt: string; dueAt: string; practiceId?: string; foodUrl?: string; assessment?: TreatAssessment; translation?: { title: string; description: string } }
export interface Progress { id: string; userId: string; deadlineId: string; closedAt?: string; lane?: Lane }
export interface Step { id: string; progressId: string; title: string; plannedAt: string; done: boolean }
export interface Pet { id: string; userId: string; name: string }
export interface Feeding { id: string; petId: string; progressId: string; createdAt: string; foodUrl?: string }

export type Draft = Pick<Deadline, 'title' | 'description' | 'dueAt' | 'practiceId'> & { kind?: Kind };
export type StepDraft = Omit<Step, 'progressId'>;
export type DeadlineItem = Deadline & { progress?: Progress; steps: Step[] };
export type BoardWithRole = Board & { role: Role };
export interface Session { token: string; user: User }
export interface Workspace { boards: BoardWithRole[]; invitations: Array<Invitation & { boardName: string }> }
export interface BoardSummary { total: number; done: number; pet: Pet; feedings: number; recent: Feeding[] }
export interface DeadlinePage { items: DeadlineItem[]; pages: number; page: number; summary: BoardSummary }
export interface Members { people: Array<User & { role: Role }>; invitations: Invitation[] }
export interface BoardEvent { type: 'board.changed'; boardId: string; userId?: string }

export interface Practice { id: string; boardId: string; date: string; startsAt: string; endsAt: string; title: string; titleEn?: string; room: string }
export interface QueueEntry { id: string; deadlineId: string; userId: string; joinedAt: string; servedAt?: string }
export interface QueueView { practice: Practice; entries: Array<QueueEntry & { name: string }> }
export interface PlannerData { items: DeadlineItem[]; practices: Practice[] }
