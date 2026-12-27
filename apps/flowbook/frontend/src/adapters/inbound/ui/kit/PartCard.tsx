import { roleName } from '../../../../domain/flow/words';
import type { Part } from '../../../../domain/kit/kit';
import type { Sample } from '../../../../domain/kit/sample';
import { samplesOf } from '../../../../domain/kit/sample';
import { describeRemoval } from '../../../../domain/look/removal';
import { useTheme } from '../common/theme';
import type { Mark } from '../look/BodySurface';
import { BodySurface } from '../look/BodySurface';
import type { PreparedKit } from '../look/preparedKit';
import sampleImage from './sample-image.svg';

const typeNames = { TEXT: '글자', FLAG: '참·거짓', CHOICE: '선택지', IMAGE: '이미지' } as const;
const noMarks: ReadonlyMap<string, readonly Mark[]> = new Map();
const goesNowhere = () => false;
const ignore = () => undefined;
const sampleUrl = () => sampleImage;

export function PartCard({ part, kit }: { readonly part: Part; readonly kit: PreparedKit }) {
  const removed = kit.part(part.id)?.removed ?? [];
  return (
    <article className="part" id={`part-${part.id}`} aria-label={part.name}>
      <header>
        <h3>{part.name}</h3>
        <code>{part.id}</code>
        <span className="badge" data-tone="plain">
          {roleName(part.role)}
        </span>
      </header>
      <dl className="usage">
        <dt>쓰는 경우</dt>
        <dd>{part.whenToUse}</dd>
        <dt>쓰지 않는 경우</dt>
        <dd>{part.whenNotToUse}</dd>
        {part.inputs.length > 0 && (
          <>
            <dt>입력값</dt>
            <dd>
              {part.inputs
                .map((input) => {
                  const options = input.options.length === 0 ? '' : ` ${input.options.join(', ')}`;
                  return `${input.name} (${typeNames[input.type]}${options}${input.required ? ', 필수' : ''})`;
                })
                .join(' · ')}
            </dd>
          </>
        )}
        {part.slots.length > 0 && (
          <>
            <dt>자리</dt>
            <dd>
              {part.slots.map((slot) => `${slot.name}: ${slot.accepts.map(roleName).join(', ')}`).join(' · ')}
            </dd>
          </>
        )}
      </dl>
      {removed.length > 0 && (
        <div className="strip">
          <strong>안전하지 않아 걸러낸 모양 {removed.length}개</strong>
          <ul>
            {removed.map((removal, index) => (
              <li key={index}>{describeRemoval(removal)}</li>
            ))}
          </ul>
        </div>
      )}
      <div className="samples">
        {samplesOf(part, 'sample').map((sample) => (
          <SampleView key={sample.name} sample={sample} part={part} kit={kit} />
        ))}
      </div>
    </article>
  );
}

function SampleView({
  sample,
  part,
  kit,
}: {
  readonly sample: Sample;
  readonly part: Part;
  readonly kit: PreparedKit;
}) {
  const theme = useTheme();
  return (
    <figure>
      <BodySurface
        body={{ elements: [sample.element], parts: 1, pieces: 0 }}
        kit={kit}
        theme={theme}
        label={`${part.name}, ${sample.name}`}
        marks={noMarks}
        assetUrl={sampleUrl}
        leads={goesNowhere}
        mode="follow"
        onPress={ignore}
        onPick={ignore}
      />
      <figcaption>{sample.name}</figcaption>
    </figure>
  );
}
