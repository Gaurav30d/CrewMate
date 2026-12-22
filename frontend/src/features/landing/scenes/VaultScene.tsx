import { At, SceneTitle, type SceneProps } from './kit'

export const VaultScene = ({ t }: SceneProps) => (
  <>
    <SceneTitle tabs={['All', 'Planned', 'In progress']} active="All">
      Idea Vault
    </SceneTitle>
    <At t={t} at={0.55} className="absolute inset-x-[5%] bottom-[4%] rounded-md border border-line-strong bg-white px-[0.9em] py-[0.55em] text-ink-muted">
      Write down an idea…
    </At>
  </>
)
